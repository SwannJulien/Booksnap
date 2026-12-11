# Règles métier — Contraintes structurelles de la base

> Les règles qui ne sont écrites nulle part dans le code applicatif mais que la
> base impose : clés étrangères, cascades, index uniques, triggers. Elles
> déterminent ce qui est **possible**, ce qui est **irréversible**, et ce qui
> **échoue** — souvent au pire moment.
>
> Toutes les contraintes de ce document ont été **vérifiées sur la base en
> service**, pas seulement lues dans les migrations.

Documents liés :
[règles emprunts/réservations](REGLES-METIER-EMPRUNTS-RESERVATIONS.md) ·
[règles accès](REGLES-METIER-ACCES.md) ·
[règles paramètres](REGLES-METIER-PARAMETRES.md)

---

## Table des matières

- [1. Pourquoi ce document existe](#1-pourquoi-ce-document-existe)
- [2. Supprimer un livre ou une copie](#2-supprimer-un-livre-ou-une-copie)
- [3. Supprimer un utilisateur](#3-supprimer-un-utilisateur)
- [4. Supprimer une bibliothèque](#4-supprimer-une-bibliothèque)
- [5. `copy.status` appartient aux triggers](#5-copystatus-appartient-aux-triggers)
- [6. Index uniques partiels : les règles invisibles](#6-index-uniques-partiels--les-règles-invisibles)
- [7. Dérive du schéma réel](#7-dérive-du-schéma-réel)
- [8. Les colonnes d'audit ne sont pas des clés étrangères](#8-les-colonnes-daudit-ne-sont-pas-des-clés-étrangères)
- [9. Récapitulatif des cascades](#9-récapitulatif-des-cascades)
- [10. Le journal de cycle de vie](#10-le-journal-de-cycle-de-vie)

---

## 1. Pourquoi ce document existe

Une partie des règles métier de Booksnap n'est pas dans le service : elle est
dans la définition des tables. Une clé étrangère sans `ON DELETE` **interdit**
une suppression ; une clé étrangère `ON DELETE CASCADE` la rend **silencieuse et
irréversible**. Les deux se voient mal en lisant le code Java.

Ces contraintes ne sont pas homogènes dans Booksnap. Certaines protègent,
d'autres détruisent, parfois sur la même entité.

---

## 2. Supprimer un livre ou une copie

### Les contraintes

```
copy.book_id       → book(id)     ON DELETE CASCADE
borrowing.copy_id  → copy(id)     (aucune action → NO ACTION)
hold.copy_id       → copy(id)     (aucune action → NO ACTION)
```

### Ce que cela implique

**La suppression est logique, et ces clés étrangères ne gênent plus personne.**
Depuis `V9` (US-01), `book` et `copy` portent une colonne `deleted_at`. Supprimer
une copie ou un livre, c'est horodater cette colonne : plus aucun `deleteById`
n'est appelé sur ces deux tables, donc plus aucune ligne n'est détruite, donc les
`NO ACTION` ne s'opposent à rien et la `CASCADE` de `copy.book_id` ne se déclenche
jamais. L'historique de prêt des élèves est conservé intégralement.

**`NULL` veut dire vivant.** Toute lecture exposée par l'API filtre
explicitement `deleted_at IS NULL` — liste et recherche de livres, lectures
unitaires, comptes de copies, contrôles d'unicité. Le filtrage est écrit requête
par requête et non déclaré une fois pour toutes sur les entités
(`@SQLRestriction`), parce que les écrans d'archive doivent lire exactement les
lignes que ce filtre exclut. **Conséquence : une requête qui oublie le filtre
n'échoue nulle part, elle fait simplement réapparaître un livre supprimé.**

**Règle : un emprunt ou une réservation *en cours* bloque la suppression ; son
historique ne la bloque pas.** « En cours » vaut quatre statuts et seulement
quatre — `borrowing` en `borrowed` ou `overdue`, `hold` en `pending` ou `active`
(les constantes `Status.ACTIVE` des deux énumérations). Un emprunt `returned`
vieux de trois ans, une réservation `expired` ou `fulfilled` ne s'opposent plus à
rien. Le refus est un **409** explicite, porté par
`CopyHasActiveLoanOrHoldException` et `BookHasActiveLoanOrHoldException`.

Une réservation `pending` n'a pas de copie attachée : elle bloque le **livre** et
aucune copie en particulier.

**Supprimer un livre supprime logiquement toutes ses copies**, dans la même
transaction. Laisser des copies vivantes sous un livre supprimé donnerait des
copies inatteignables par le catalogue mais toujours empruntables.

**Le contrôle et l'écriture partagent une transaction**, et ce n'est pas
décoratif : horodater `deleted_at` ne viole aucune clé étrangère, donc un emprunt
créé entre les deux donnerait une copie supprimée **et** empruntée sans la moindre
erreur. L'autre moitié de cette fenêtre est la lecture filtrée de la création
d'emprunt, qui refuse une copie supprimée.

**`deleted_at` et `copy.status` sont deux axes indépendants.** Une copie supprimée
reste `available` et `Status.isBorrowable()` répond toujours `true` : `status`
appartient aux triggers ([§5](#5-copystatus-appartient-aux-triggers)),
et un retour d'emprunt écraserait toute valeur écrite ici. Ce qui refuse l'emprunt
d'une copie supprimée est la lecture filtrée, jamais le statut.

**La couverture n'est pas supprimée.** La notice n'étant pas détruite, elle reste
consultable depuis l'archive ; une image orpheline coûte moins qu'une vignette
manquante.

**Conséquence d'autorisation :** `DELETE /books/{id}` **et** `DELETE /copies/{id}`
sont réservés à l'`ADMIN` ([règles accès §4.1](REGLES-METIER-ACCES.md)). La raison
n'est plus la cascade : c'est que plus rien ne protège par accident un emprunt
ancien, donc retirer une notice ou une copie du fonds devient une décision sur
l'archive.

---

## 3. Supprimer un utilisateur

### Les contraintes

```
borrowing.user_id    → users(id)  ON DELETE CASCADE
hold.user_id         → users(id)  (aucune action → NO ACTION)
notification.user_id → users(id)  (aucune action → NO ACTION)
```

### Ce que cela implique

L'asymétrie est ici **dangereuse dans les deux sens** :

- L'usager n'a **que** des emprunts → la suppression réussit et **détruit
  silencieusement tout son historique de prêts**.
- L'usager a une réservation ou une notification → la suppression **échoue** sur
  une violation de clé étrangère.

Le comportement dépend donc des données de la personne, ce qui est le pire cas
de figure : imprévisible, et destructeur quand il réussit.

> **Règle absolue : un utilisateur n'est jamais supprimé physiquement.** La
> désactivation (`is_active = false`) est la seule opération offerte par
> l'interface. Voir [règles accès §6](REGLES-METIER-ACCES.md).

---

## 4. Supprimer une bibliothèque

### Les contraintes

```
copy.library_id → library(id)  (aucune action → NO ACTION)
hold.library_id → library(id)  (aucune action → NO ACTION)
```

Une bibliothèque référencée par la moindre copie ou réservation **ne peut pas
être supprimée**.

### Pourquoi « supprimer quand c'est vide » ne suffit pas

Pour vider une bibliothèque qui ferme, il faudrait supprimer ses copies — ce que
la [§2](#2-supprimer-un-livre-ou-une-copie) interdit dès qu'une copie a un
historique d'emprunt. L'administrateur se retrouve dans une impasse : impossible
de supprimer la bibliothèque, impossible de la vider.

### La règle retenue

| Opération | Condition | Effet |
|---|---|---|
| **Archiver** (`library.is_active = false`) | toujours possible | La bibliothèque disparaît des sélecteurs, aucun nouvel emprunt ni réservation. Copies et historique restent consultables. |
| **Supprimer** | aucune `copy`, aucun `borrowing` actif, aucun `hold` actif | Suppression physique. Réservée à la bibliothèque créée par erreur. |

L'archivage est l'opération du quotidien ; la suppression ne sert qu'au cas
« créée par erreur, encore vide ».

---

## 5. `copy.status` appartient aux triggers

Hors création d'une copie, le code applicatif n'écrit `copy.status` que pour la
déclarer `lost` (depuis `available`) ou retrouvée (`lost` vers `available`) ; tout
le reste appartient aux triggers — y compris `lost`, quand un emprunt est marqué
perdu — et `damaged` ne s'écrit qu'en psql. Quatre
triggers synchronisent le statut depuis `borrowing` et `hold`. Le détail des
règles est dans [règles emprunts §5](REGLES-METIER-EMPRUNTS-RESERVATIONS.md).

Deux conséquences pour toute nouvelle fonctionnalité qui touche aux prêts :

1. **L'entité en mémoire est périmée** après une écriture déclenchant un
   trigger. Il faut `saveAndFlush(...)` puis `entityManager.refresh(copy)`.
2. **L'ordre des flushs détermine le statut final** quand plusieurs écritures
   ont lieu dans la même transaction. Un retour suivi d'une promotion de
   réservation ne fonctionne que si la mise à jour de l'emprunt atteint la base
   **avant** celle de la réservation.

Ces règles s'appliqueront telles quelles au renouvellement et à la suspension.

Toute écriture de `copy.status` est journalisée par un trigger
([§10](#10-le-journal-de-cycle-de-vie)) : celles des triggers ci-dessus comme un
`UPDATE` lancé à la main en psql.

---

## 6. Index uniques partiels : les règles invisibles

Ces index portent des règles métier que rien ne signale dans le code Java.

| Index | Règle imposée |
|---|---|
| `uq_borrowing_one_active_per_copy` sur `borrowing(copy_id) WHERE status IN ('borrowed','overdue')` | Une copie ne peut avoir **qu'un seul emprunt actif**. Une double sortie échoue en base. |
| `uq_hold_one_active_per_user_book` sur `hold(user_id, book_id) WHERE status IN ('pending','active')` | Un usager ne peut avoir **qu'une réservation en cours par livre**. |
| `idx_hold_pending_queue` sur `hold(book_id, created_date) WHERE status = 'pending'` | Matérialise l'ordre de la file d'attente : `created_date` **est** la position. |

**À retenir pour les nouvelles tables :** un index unique partiel est la bonne
façon d'exprimer « une seule ligne dans tel état ». C'est aussi la seule façon
correcte de garantir une ligne globale unique dans `app_setting`
([règles paramètres §1](REGLES-METIER-PARAMETRES.md)).

---

## 7. Dérive du schéma réel

**Le mécanisme qui produisait la dérive est fermé depuis l'US-001.** Le schéma
appartient à Flyway (`server/src/main/resources/db/migration`), et
`ddl-auto=validate` interdit à Hibernate d'y toucher. La dérive **déjà
constituée**, elle, reste à résorber : les sections ci-dessous en font
l'inventaire.

### Comment la dérive s'est constituée

Trois chemins appliquaient chacun une partie des modifications, sans qu'aucun ne
sache ce que les deux autres avaient fait :

| Chemin | Ce qu'il appliquait | Ce qu'il ratait |
|---|---|---|
| `schema.sql` monté dans `/docker-entrypoint-initdb.d/` | tout, mais **uniquement** à la création du volume `booksnap-db-data` | toute base déjà existante |
| `ddl-auto=update` | tables et colonnes des entités JPA | énumérations, index partiels, triggers, domaines, colonnes hors entité — et **jamais** un changement de type |
| `ALTER` tapé à la main | ce qui était tapé | toutes les autres bases |

`schema.sql` et `dewey.sql` sont **supprimés** : ils n'étaient déjà plus montés
ni joués, remplacés par `V1__baseline_schema.sql` et `V2__dewey_reference_data.sql`.
`V1` a été généré depuis la base **en service**, pas depuis `schema.sql`, parce
que c'est elle qui faisait foi.

### Dérive résorbée

`V3__drop_orphan_enum_types.sql` a supprimé deux types énumérés que
`ddl-auto=update` avait créés en doublon, et quatre casts implicites associés :

| Type orphelin | Doublonnait | Utilisé par |
|---|---|---|
| `keystage` | `key_stage` | aucune colonne |
| `status` | `hold_status` | aucune colonne |

Leur origine mérite d'être retenue, parce qu'elle explique pourquoi la dérive
était silencieuse : à la création, Hibernate dérivait le nom du type PostgreSQL
du nom de la classe Java — trois enums Java s'appellent `Status`, un `KeyStage`.
À la validation, en revanche, il compare le **code JDBC** et pas ce nom. Le même
outil créait donc des types en trop sans jamais protester ensuite de leur
présence.

### Sensibilité à la casse — corrigée par V4

`V4__users_email_citext.sql` a converti les trois colonnes qui portaient une
contrainte UNIQUE tout en étant sensibles à la casse :

| Colonne | Avant | Après | Enjeu |
|---|---|---|---|
| `users.email` | `varchar(255)` | domaine `email` (`citext` + CHECK) | identifiant de connexion |
| `author.name` | `varchar(255)` | `citext` | dédoublement du catalogue |
| `genre.name` | `varchar(255)` | `citext` | idem |
| `users.parent_email` | domaine `email` | inchangé | était déjà conforme |
| `library.name` | `varchar(255)` | inchangé | `schema.sql` la déclarait `TEXT`, pas `CITEXT` |

`Alice@school.org` et `alice@school.org` sont désormais le même compte, et
« J.K. Rowling » / « J.K. ROWLING » le même auteur.

> #### `citext` seul ne suffit pas : `stringtype=unspecified` est obligatoire
>
> Le pilote JDBC envoie les paramètres de `setString()` typés `varchar` par
> défaut. PostgreSQL résout alors `citext = varchar` en comparaison **`text`**,
> et la casse redevient significative — silencieusement. Mesuré sur la base :
>
> | Comparaison | Résultat |
> |---|---|
> | `email = 'Alice@…'` (littéral non typé) | 1 ligne ✅ |
> | `email = 'Alice@…'::varchar` | **0 ligne** ❌ |
> | `email = 'Alice@…'::citext` | 1 ligne ✅ |
>
> D'où `?stringtype=unspecified` dans l'URL JDBC
> (`application.properties`) : le paramètre part non typé et le serveur l'infère
> en `citext`. **Retirer ce paramètre casse l'insensibilité à la casse sans
> qu'aucun test de schéma ni aucune erreur ne le signale.**
>
> L'asymétrie mérite d'être connue : l'**unicité** est protégée dans tous les
> cas, parce que la valeur est convertie en `citext` à l'écriture avant d'être
> indexée. Seule la **recherche** dépend du typage du paramètre. Un doublon
> serait donc refusé, mais le compte resterait introuvable.

Conséquence côté entités : `ddl-auto=validate` compare le nom du type déclaré
dans `@Column(columnDefinition = …)` à celui reporté par le pilote. `User.email`
porte `"email"` (le nom du **domaine**), `Author.name` et `Genre.name` portent
`"citext"`. Le type Java reste `String`.

`BookApiMapper` normalisait la casse en code (`toLowerCase()` pour les genres,
title-case pour les auteurs). **Supprimé** : ce contournement était devenu
redondant, et il était de toute façon imparfait —
`normalizeToTitleCase("j.k. rowling")` rendait `J.k. Rowling`, qui ne retrouvait
pas `J.K. Rowling`. Seul le `trim()` subsiste : `citext` normalise la casse, pas
les espaces.

La casse saisie est désormais **conservée au stockage** et ne sert plus à
distinguer. Vérifié de bout en bout : `"j.k. rowling"` retrouve `J.K. Rowling`,
`"MYSTERY"` retrouve `Mystery`, et un genre réellement nouveau (`"Space Opera"`)
est créé tel quel au lieu d'être aplati en minuscules.

### Dérive ouverte

Curiosité non élucidée : `users.parent_email` était déjà sur le domaine `email`
alors que `users.email` n'y était pas, dans la même table. `parent_email` n'est
mappé par aucun champ de l'entité `User` — Hibernate ne l'a donc ni créée ni
modifiée. Les deux colonnes ont divergé par un chemin qu'on ne peut plus
reconstituer. C'est précisément l'argument pour Flyway : une modification non
versionnée ne laisse aucune trace de quand ni pourquoi elle a eu lieu.

### Règle de travail

Toute modification de schéma est une **nouvelle migration** `V<n>__<description>.sql`
dans `server/src/main/resources/db/migration`, appliquée au démarrage du backend
depuis l'IDE. Jamais un `ALTER` tapé à la main sur la base en service — et jamais
la modification d'une migration déjà appliquée, dont Flyway vérifie le checksum.

Le schéma réel est désormais reconstituable depuis les migrations, mais la
commande reste le moyen le plus rapide de lever un doute sur un type :

```bash
docker exec booksnap-postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "\d users"'
```

Ce que `validate` ne rattrapera pas : il tolère les variantes temporelles
PostgreSQL. Les champs d'audit `created_date` / `last_modified_date` sont
`timestamp with time zone` en base et `LocalDateTime` côté entité — écrits avec
fuseau, relus sans. Ce n'est pas de la dérive de schéma, mais c'est une
imprécision de modélisation qu'aucun outil ne signalera.

---

## 8. Les colonnes d'audit ne sont pas des clés étrangères

Dix tables portent `created_by`, `created_date`, `last_modified_by`,
`last_modified_date` — `author`, `book`, `borrowing`, `copy`, `cover`, `genre`,
`hold`, `library`, `users` et `auth_identity`. Elles sont remplies par
`AuditingEntityListener`, qui demande l'auteur courant à `AuditorAwareImpl`.

### Ce qui est enregistré : l'adresse email

`auth.getName()` renvoie le `username` du `UserDetails`, et
`AuthenticatedUser.getUsername()` renvoie l'email. **C'est un choix, pas un effet
de bord de l'API.**

| Option | Pour | Contre |
|---|---|---|
| Email | Lisible directement en base, sans jointure | Change si l'adresse change |
| Identifiant numérique | Stable définitivement | Illisible sans jointure |

L'email l'emporte parce que ces colonnes servent à **remonter une trace**, le
plus souvent depuis `psql` au moment où l'on cherche qui a saisi quoi. Un
identifiant numérique obligerait à une jointure à chaque fois, pour une colonne
qui n'est consultée que dans ce contexte.

Le prix est assumé : une adresse corrigée laisse les anciennes lignes au nom de
l'ancienne. **C'est un journal de ce qui était vrai au moment de l'écriture**, pas
une référence vers un compte.

> **Ne jamais transformer ces colonnes en clé étrangère vers `users`.** Une
> contrainte les rendrait sensibles à l'état du compte, alors qu'un utilisateur
> n'est de toute façon jamais supprimé ([§3](#3-supprimer-un-utilisateur)). Et la
> conversion serait à sens unique : le texte déjà écrit — `system`, `NULL`, ou une
> adresse dont le compte n'existe plus — ne se convertit pas en `bigint`.
>
> Le type est `varchar(255)` partout sauf sur `auth_identity`, en `text` : sans
> contrainte, c'est sans conséquence, mais la prochaine table auditée devrait
> trancher plutôt que copier au hasard.

### Les trois valeurs possibles

| Valeur | Origine |
|---|---|
| Une adresse email | Une écriture faite par une personne connectée |
| `system` | Le bootstrap admin, le scheduler de retards — aucune session |
| `NULL` | Les lignes chargées par `seed.sql` / `covers.sql`, qui écrivent en SQL direct |

Les lignes antérieures à l'authentification (US-005) portent `system` sans que
cela désigne quoi que ce soit : l'information n'a jamais été enregistrée, et
aucune reprise n'est possible.

**`anonymousUser` n'est pas dans cette liste, et c'est le seul vrai piège.**
Spring Security fournit une `Authentication` anonyme dont `isAuthenticated()`
renvoie `true` : un `AuditorAware` naïf enregistre donc la chaîne
`"anonymousUser"` — qui ressemble à un compte et n'en est pas un — au lieu de
retomber sur `system`. `AuditorAwareImpl` écarte explicitement
`AnonymousAuthenticationToken`, et `AuditorAwareImplTest` le vérifie.

### Les mises à jour en masse contournent tout ce mécanisme

Une requête `@Modifying` est traduite directement en SQL : aucune entité n'est
chargée, `AuditingEntityListener` ne voit jamais les lignes, et les colonnes
d'audit gardent leur valeur précédente. `BorrowingRepository.markOverdue` — le
passage en retard nocturne — est dans ce cas et renseigne donc `last_modified_by`
et `last_modified_date` lui-même.

Sans cela, la ligne continuerait de désigner le bibliothécaire qui a enregistré
l'emprunt : **une modification attribuée à quelqu'un qui ne l'a pas faite**, ce
qui est pire qu'une absence d'attribution. La règle vaut pour toute requête en
masse ajoutée plus tard sur une table auditée.

---

## 9. Récapitulatif des cascades

| Clé étrangère | Comportement | Effet d'une suppression du parent |
|---|---|---|
| `copy.book_id → book` | `CASCADE` | ⚠️ Détruit toutes les copies, **toutes bibliothèques confondues** |
| `book_genre.*`, `book_author.*` | `CASCADE` | Nettoyage attendu des tables de liaison |
| `borrowing.user_id → users` | `CASCADE` | ⚠️ **Détruit tout l'historique d'emprunts** de l'usager |
| `borrowing.copy_id → copy` | `NO ACTION` | 🛡️ Bloque la suppression de la copie |
| `hold.copy_id → copy` | `NO ACTION` | 🛡️ Bloque |
| `hold.user_id → users` | `NO ACTION` | 🛡️ Bloque |
| `hold.book_id → book` | `NO ACTION` | 🛡️ Bloque |
| `hold.library_id → library` | `NO ACTION` | 🛡️ Bloque |
| `copy.library_id → library` | `NO ACTION` | 🛡️ Bloque |
| `notification.user_id → users` | `NO ACTION` | 🛡️ Bloque |
| `notification.borrowing_id → borrowing` | `NO ACTION` | 🛡️ Bloque |

🛡️ protège l'historique · ⚠️ détruit sans avertissement

> Ce tableau décrit ce que feraient ces clés **si** le parent était physiquement
> supprimé. Pour `book` et `copy`, ce cas ne se produit plus : la suppression y est
> logique depuis `V9` ([§2](#2-supprimer-un-livre-ou-une-copie)), aucun `DELETE` SQL
> n'est émis, donc ni la `CASCADE` de `copy.book_id` ni les `NO ACTION` qui pointent
> vers `copy` n'entrent en jeu. Les autres lignes restent d'actualité.

---

## 10. Le journal de cycle de vie

`lifecycle_event` (depuis `V10`) consigne ce qui arrive à un livre et à une copie :
création, modification, changement de statut, suppression, emprunt, retard,
retour et les quatre temps d'une réservation. Les colonnes d'audit disent **qui en
dernier** ; le journal dit **ce qui s'est passé**.

**Il est en ajout seul.** Un trigger refuse tout `UPDATE` et tout `DELETE` sur la
table. Rien dans l'application ne les émet, et il n'y a pas de purge.
`TRUNCATE` n'est pas bloqué : seul `reset.sql` le lance, pour une base de
développement.

**Il n'a aucune clé étrangère, délibérément** — ni vers `book`, `copy`, `library`,
`borrowing`, `hold`, ni vers `users` (`student_id` compris). Une clé vers `book`
détruirait le journal à la première suppression physique (`CASCADE`) ou la
rendrait impossible (`NO ACTION`). Les identifiants y sont des références mortes,
assumées comme telles. Ne jamais en ajouter « pour l'intégrité ».

**Il est la source unique de l'historique et de la future vue d'analyse.** Un
graphique est une requête d'agrégation sur cette table, sans stockage à part. Les
axes de regroupement (livre, copie, bibliothèque, élève, type, date) sont des
colonnes indexées ; les libellés d'époque (titre, code d'identification, section,
anciennes et nouvelles valeurs) sont dans `detail`. Le niveau et la maison de
l'élève sont ceux **du moment** : ils changent chaque année.

**Les événements métier se comptent, les changements de statut non.** Un emprunt
produit deux lignes : `copy_status_changed` (`available → borrowed`) et `borrowed`.
Les emprunts se comptent sur `type = 'borrowed'` et sur lui seul ; un
`count(*) WHERE book_id = …` mêle emprunts, retours, retards et changements de
statut, et rend un chiffre plausible et faux. `copy_status_changed` sert la
chronologie d'une copie.

**Qui écrit quoi.** Tout est écrit par des triggers `AFTER` sur `book`, `copy`,
`borrowing` et `hold`, dans la transaction de l'opération : une opération annulée
ne laisse rien. L'acteur est l'adresse e-mail de la personne connectée, transmise
à la base par le paramètre `booksnap.actor` que `ActorAwareJpaTransactionManager`
pose à chaque transaction en écriture ; sans lui (psql, script, ordonnanceur),
c'est `system`.

**Les lignes reprises.** `V10` a repris l'existant — créations, emprunts, retours,
réservations, suppressions — avec `backfilled = true`. Les retours et les
transitions de réservation sont datés par `last_modified_date`, écrasée par toute
écriture ultérieure : leur `approximate_date` vaut `true`. L'analyse décide si elle
les exclut. Les changements de statut, les modifications et les retards antérieurs
à `V10` ne sont pas repris : aucune date ne les conserve.
