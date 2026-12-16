# US-01 — Une bibliothèque en activité, quel que soit le jour

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Mode démo |
| **Statut** | approved — 2026-12-15 |
| **Nature** | feature |
| **Dépend de** | — |
| **Bloque** | [US-02](../US-02-comptes-demo-connexion/US-02-comptes-demo-connexion-spec.md) (les comptes de démo viennent de ce jeu) |
| **Portée** | db (jeu de données, scripts de la base) + CI |
| **Casse l'existant ?** | Oui. La remise à zéro de la base de développement charge le jeu de démo au lieu de `seed.sql` : les comptes `admin@admin.com` et `librarian@librarian.com` et les emprunts saisis à la main disparaissent au premier reset. Le job des tests du backend de la CI charge le jeu de démo au lieu de `seed.sql`. Les tests de bout en bout gardent `seed.sql` : leur harnais construit sa propre base, en local comme le jour où la CI les lancera. |

---

## Story

**En tant que** visiteur de la démo, connecté comme administrateur ou bibliothécaire
**je veux** trouver une bibliothèque en activité, quel que soit le jour où j'arrive :
des emprunts en cours et en retard, des réservations en file et à retirer, des
copies abîmées et perdues, une archive, un historique et des statistiques remplis
**afin de** voir tout ce que BookSnap sait faire sans avoir à créer moi-même la
situation qui le montre.

---

## Contexte

### Le jeu actuel ne contient ni emprunt ni réservation

`server/sql/seed.sql` crée 2 bibliothèques, 9 élèves, 10 livres et 22 copies,
toutes `available`, toutes dans la bibliothèque 1 :

```sql
-- server/sql/seed.sql
-- Insert Copies (each book has 1-3 copies, all in library 1)
INSERT INTO copy (book_id, section_name, identification_code, library_id, status) VALUES
(1, 'Fiction', 'FIC-ROW', 1, 'available'),
...
```

Il n'insère aucune ligne dans `borrowing`, `hold` ni `lifecycle_event`, et aucun
compte du personnel. Les emprunts de la base de développement (25 rendus,
2 en retard) et ses comptes `admin@admin.com` / `librarian@librarian.com` ont été
saisis à la main ; aucun fichier ne les recrée.

### Qui charge quoi aujourd'hui

| Qui | Commande | Fichiers chargés |
|---|---|---|
| Remise à zéro du développement | `server/scripts/reset-dev-db.sh` | `reset.sql`, Dewey (`V2`), `seed.sql`, `covers.sql` |
| Premier chargement d'une base vide | `server/scripts/load-dev-fixtures.sh` | `seed.sql`, `covers.sql` |
| CI, avant les tests du backend | `.github/workflows/ci.yml:75` : `bash scripts/load-dev-fixtures.sh --yes` | idem |
| Harnais de bout en bout | `web/test/e2e/support/global-setup.js:10` : `load-dev-fixtures.sh --database booksnap_e2e`, puis `load-e2e-accounts.sh` | idem, puis `e2e-accounts.sql` |

`e2e-accounts.sql` fait d'alice, bob et clara (des élèves de `seed.sql`) les
comptes de connexion des tests de bout en bout, et `load-e2e-accounts.sh` vérifie
qu'il y en a exactement trois (« did seed.sql change? »).

`reset-dev-db.sh` garde le schéma et `flyway_schema_history` ; il recharge Dewey
parce que `reset.sql` le vide, et vide `cover` parce que `reset.sql` l'oublie
(`.claude/CLAUDE.md`, « Dev database scripts »).

### Ce que les écrans lisent

- **Statistiques du tableau de bord** : les emprunts dont `start_date` tombe dans
  la période (`BorrowingRepository`, `b.startDate BETWEEN :from AND :to`). Une
  période va de son début calendaire à aujourd'hui (`docs/adr/0012`).
- **Historique d'un livre ou d'une copie** : les lignes de `lifecycle_event`,
  triées par `occurred_at`. Les triggers les écrivent avec `occurred_at` à
  `now()` (`V10__lifecycle_event.sql:42`) : un emprunt inséré en SQL avec une
  `start_date` passée produit un événement daté du jour du chargement. La table a
  les colonnes `backfilled` et `approximate_date`, et refuse `UPDATE` et `DELETE`
  (`docs/adr/0004`).
- **Retards** : `OverdueBorrowingScheduler` marque `overdue` les emprunts échus,
  à 00:05 et au démarrage ; `HoldExpirationScheduler` expire de même les
  réservations `active` dont la fenêtre de retrait est passée.

### Contraintes du modèle

- `uq_borrowing_one_active_per_copy` : une copie a au plus un emprunt `borrowed`
  ou `overdue`. Tout `INSERT` dans `borrowing` met la copie à `borrowed`, quel que
  soit le statut inséré ; `borrowing_check` impose `start_date <= end_date`
  (`.claude/CLAUDE.md`, « Integration tests and the dev database »).
- `uq_hold_one_active_per_user_book` : un élève a au plus une réservation
  `pending` ou `active` par livre.
- `copy.status` est tenu par les triggers (`.claude/CLAUDE.md`, « Copy status is
  owned by database triggers ») ; `damaged` n'a pas d'API et s'écrit en SQL.
- Un livre ou une copie supprimés gardent leur ligne avec `deleted_at`
  (`docs/adr/0001`).
- `users.is_active` : `NULL` veut dire désactivé.

---

## Décisions et non-objectifs

- **Un seul jeu, le [jeu de démo](../../../GLOSSARY.md#demo), pour la démo, le
  développement et les tests du backend** — les tests du backend tournent sur
  les mêmes données en local (base de développement) et dans le job de la CI qui
  les lance. Rejeté : un jeu de démo à côté de `seed.sql` pour le développement
  (deux jeux pour les mêmes usages), et le job des tests du backend resté sur
  `seed.sql` (un test qui ne passe que sur l'un des deux jeux serait découvert
  tard).
- **Les tests de bout en bout gardent `seed.sql` et `e2e-accounts.sql`** — leurs
  specs en dépendent par leurs titres et leurs comptes (11 fichiers sur 16 lisent
  alice, bob, clara, « Sapiens » ou « The Hobbit ») ; les migrer n'apporte rien à
  la démo, et un jeu dont les dates suivent le jour du chargement rendrait leurs
  comptages moins stables. Leur base ne vient pas d'une étape de la CI : leur
  harnais reconstruit `booksnap_e2e` à chaque lancement
  (`web/test/e2e/support/global-setup.js`). Le jour où la CI les lancera, elle
  passera par ce harnais et ils verront les mêmes données qu'en local.
  `seed.sql` ne sert plus qu'à eux. Rejeté : migrer les tests de bout en bout sur
  le jeu de démo (réécriture de 11 fichiers pour un seul jeu à tenir).
- **Lancer les tests de bout en bout dans la CI est hors de feat-12** — la CI ne
  les lance pas aujourd'hui (`.github/workflows/ci.yml` : tests du backend, puis
  lint et build du frontend) ; c'est un sujet distinct du mode démo.
- **Les dates sont relatives au jour du chargement**, pour que le jeu montre les
  mêmes situations quel que soit ce jour. Rejeté : des dates fixes, comme dans
  `seed.sql`, qui laissent la démo sans retard ni réservation au bout de quelques
  semaines.
- **L'historique des emprunts passés est daté de leurs propres dates**, pas du
  jour du chargement, pour que l'historique d'un livre raconte une année.
- **Le contenu garanti est celui des scénarios** : environ 30 livres connus avec
  leur couverture Open Library, environ 40 élèves dans les 4 maisons et sur tous
  les niveaux, 2 bibliothèques avec des copies dans chacune, et les situations
  listées. Les nombres exacts sont laissés au plan ; les minimums des scénarios
  ne le sont pas.
- **Le jeu crée les deux [comptes de démo](../../../GLOSSARY.md#demo) et deux
  autres bibliothécaires** (voir [README](../README.md#décisions-qui-valent-pour-toute-la-feature)).
  Les deux autres bibliothécaires permettent d'essayer le changement de rôle, la
  désactivation et la suppression sur des comptes que US-03 ne protège pas.
- **Les maisons restent celles de `seed.sql`** (Goya, Velazquez, Picasso, Dali)
  et les bibliothèques gardent leurs noms, Preschool et Primary.
- **Supposé, non confirmé** : en septembre, la période « this school year »
  ne couvre que quelques jours (`docs/adr/0012`) ; le jeu ne le contourne pas.

**Hors de cette story** : la planification de la remise à zéro et le
redémarrage du backend (feat-13) ; le mode démo et ce qu'il protège (US-02 à
US-04).

---

## Scénarios

Dans les scénarios, **J** est le jour du chargement, et « après une remise à
zéro le jour J » veut dire : la commande de remise à zéro vient de s'exécuter sur
une base jetable, le jour J.

### Scénario : la remise à zéro charge le jeu de démo et garde le schéma

```gherkin
Given une base dont le schéma a été construit par Flyway et qui contient des données
When la commande de remise à zéro s'exécute sur cette base
Then la base ne contient plus aucune des données d'avant
And elle contient le jeu de démo
And flyway_schema_history n'a pas changé
And la classification Dewey est chargée
```

### Scénario : le jeu de démo contient deux bibliothèques qui ont chacune des copies

```gherkin
Given une remise à zéro le jour J
Then les bibliothèques Preschool et Primary existent
And chacune possède au moins 10 copies non supprimées
```

### Scénario : le jeu de démo contient au moins 25 livres qui ont tous une couverture

```gherkin
Given une remise à zéro le jour J
Then au moins 25 livres non supprimés existent, de fiction et documentaires
And chacun a une couverture
```

### Scénario : le jeu de démo répartit les élèves dans les quatre maisons et tous les niveaux

```gherkin
Given une remise à zéro le jour J
Then au moins 35 élèves actifs existent
And chacune des maisons Goya, Velazquez, Picasso et Dali compte au moins un élève actif
And chacun des niveaux Pre-school, KS-1, KS-2, KS-3, KS-4 et KS-5 compte au moins un élève actif
And au moins 2 élèves sont désactivés
```

### Scénario : le jeu de démo crée les deux comptes de démo et deux autres bibliothécaires

```gherkin
Given une remise à zéro le jour J
Then admin@example.com est un administrateur actif nommé « Demo Administrator », qui se connecte avec le mot de passe « booksnap-admin »
And librarian@example.com est un bibliothécaire actif nommé « Demo Librarian », qui se connecte avec le mot de passe « booksnap-librarian »
And au moins deux autres bibliothécaires actifs existent
```

### Scénario : le jeu de démo contient des emprunts à l'heure, dus aujourd'hui et dus demain

```gherkin
Given une remise à zéro le jour J
Then au moins un emprunt en cours a pour échéance J
And au moins un emprunt en cours a pour échéance J+1
And au moins 5 emprunts en cours ont une échéance postérieure à J+1
And aucun de ces emprunts n'est marqué en retard
```

### Scénario : le jeu de démo contient des emprunts en retard dans chaque bibliothèque

```gherkin
Given une remise à zéro le jour J
Then au moins 4 emprunts sont en retard, avec des échéances allant de J-2 ou plus récent à J-30 ou plus ancien
And chaque bibliothèque a au moins un emprunt en retard
And chacun est marqué en retard dès le chargement, sans attendre le passage nocturne
```

### Scénario : le jeu de démo contient une file d'attente de réservations sur un même livre

```gherkin
Given une remise à zéro le jour J
Then un livre a au moins 2 réservations en attente dans la même bibliothèque, de deux élèves différents
```

### Scénario : le jeu de démo contient des réservations à retirer qui se terminent aujourd'hui et demain

```gherkin
Given une remise à zéro le jour J
Then au moins une réservation à retirer a une fenêtre de retrait qui se termine le jour J
And au moins une réservation à retirer a une fenêtre de retrait qui se termine le jour J+1
And la copie mise de côté pour chacune est en statut on_hold
```

### Scénario : le jeu de démo contient des réservations servies, expirées et annulées

```gherkin
Given une remise à zéro le jour J
Then au moins une réservation est servie, au moins une est expirée et au moins une est annulée
```

### Scénario : le jeu de démo contient une copie abîmée, une copie perdue et un emprunt perdu

```gherkin
Given une remise à zéro le jour J
Then au moins une copie non supprimée est abîmée
And au moins une copie non supprimée est perdue
And au moins un emprunt est un emprunt perdu
```

### Scénario : le jeu de démo remplit l'archive d'un livre et d'une copie supprimés

```gherkin
Given une remise à zéro le jour J
Then l'archive liste au moins un livre supprimé
And au moins une copie supprimée seule, dont le livre n'est pas supprimé
```

### Scénario : le jeu de démo contient des emprunts rendus sur chacun des douze derniers mois

```gherkin
Given une remise à zéro le jour J
Then pour chacun des 12 mois qui précèdent J, au moins 3 emprunts rendus ont commencé dans ce mois
And au moins un emprunt a commencé le jour J
```

### Scénario : l'historique d'un emprunt passé est daté de l'emprunt, pas du chargement

```gherkin
Given une remise à zéro le jour J
And un emprunt rendu commencé le jour D, avant J, et rendu le jour R
When on lit l'historique de sa copie
Then l'événement « borrowed » de cet emprunt est daté du jour D
And son événement « returned » est daté du jour R
```

### Scénario : deux remises à zéro à un jour d'écart montrent les mêmes situations décalées d'un jour

```gherkin
Given une remise à zéro le jour J
And une remise à zéro de la même base le jour J+1
Then chaque emprunt et chaque réservation a la même échéance relative au jour du chargement dans les deux cas
And les nombres d'emprunts, de réservations, de copies, de livres et d'élèves sont les mêmes
```

### Scénario : le tableau de bord d'un administrateur de démo montre retards et statistiques

```gherkin
Given une remise à zéro le jour J
When l'administrateur de démo ouvre le tableau de bord sur « All libraries », pour la période « This month »
Then la section « Overdue loans » liste au moins un emprunt
And les sections « Most borrowed » et « Top readers » listent chacune au moins une ligne
```

---

## Critères d'acceptation

- [x] La remise à zéro de la base de développement (`server/scripts/reset-dev-db.sh`) charge le jeu de démo ; elle garde ses options `--database` et `--yes`
- [ ] La CI charge le jeu de démo avant les tests du backend, et ces tests y passent
- [x] Le harnais de bout en bout charge toujours `seed.sql` et `e2e-accounts.sql` ; la suite de bout en bout passe sans modification de ses specs
- [x] Le chargement s'exécute sans erreur sur une base dont le schéma vient d'être construit par Flyway (le cas de la CI) comme sur une base déjà remplie (le cas du reset)
- [x] Aucun test ne charge le jeu de démo dans la base de développement partagée : les tests de cette story travaillent sur une base jetable
- [x] Le jeu de démo ne contient aucune adresse email hors du domaine `example.com`
- [x] Les couvertures du jeu sont des images Open Library (ISBN-13 d'abord, comme `covers.sql`)
- [x] `.claude/CLAUDE.md` décrit la base de développement telle que le jeu de démo la laisse (les lignes « real loans dated 2026 and 9 active students » et les commandes de chargement), et dit que les tests de bout en bout restent sur `seed.sql`
- [x] Les critères permanents de `.claude/spec/conventions.md` sont remplis

---

## Vérification de bout en bout

**Mise en place** : `docker compose up -d db` ; backend démarré une fois (schéma
à jour) ; `server/scripts/reset-dev-db.sh --yes` depuis la racine ; backend
redémarré ; `npm run dev` dans `web/`.

1. Se connecter sur `http://localhost:5000` avec `admin@example.com` /
   `booksnap-admin` → le tableau de bord s'affiche, nommé « Demo Administrator ».
2. Sur « All libraries », période « This month » → des emprunts en retard sont
   listés sous « Overdue loans », le plus ancien en retard de plusieurs semaines ;
   « Most borrowed » et « Top readers » sont remplis.
3. Passer la période à « School year », puis choisir Preschool puis Primary
   → chaque bibliothèque a ses compteurs et ses retards.
4. Ouvrir Borrowings → des emprunts dus aujourd'hui et demain apparaissent en
   tête des emprunts à l'heure ; le filtre « Late » liste les retards.
5. Ouvrir On Hold → un même livre a au moins deux élèves en file, et des
   réservations à retirer se terminent aujourd'hui et demain.
6. Ouvrir le catalogue → une trentaine de livres, tous avec une couverture ; une
   copie est « damaged », une autre « lost ».
7. Ouvrir l'historique d'un livre souvent emprunté → les emprunts et retours
   s'étalent sur les mois passés, pas tous datés d'aujourd'hui.
8. Ouvrir Archive → un livre supprimé et une copie supprimée.
9. Ouvrir Users → environ 40 élèves répartis dans les quatre maisons, deux
   comptes désactivés, et quatre membres du personnel.
10. Le lendemain (ou plus tard), refaire la remise à zéro et l'étape 2 → les mêmes
    situations, calées sur le nouveau jour.

**Nettoyage** : aucun ; la base de développement reste sur le jeu de démo.

---

## Points de vigilance

- **Ne pas laisser les triggers dater l'historique** — un emprunt passé inséré
  normalement écrit ses événements à `now()`. L'historique se lit trié par
  `occurred_at` : il raconterait une année entière au jour du chargement. Le
  journal refuse `UPDATE` : on ne corrige pas les dates après coup.
- **Ne pas compter sur le passage nocturne pour les retards** — le scheduler ne
  tourne qu'à 00:05 et au démarrage. Un jeu chargé à 10 h dont les retards sont
  insérés en `borrowed` montrerait zéro retard jusqu'au redémarrage suivant.
- **Insérer un emprunt passé met quand même la copie à `borrowed`** — tout
  `INSERT` dans `borrowing` le fait, quel que soit le statut inséré ; un
  emprunt rendu doit ensuite passer par la mise à jour qui rend la copie. Une
  copie porte au plus un emprunt en cours.
- **Ne pas lancer `reset.sql` seul** — il vide Dewey sans que Flyway le recharge
  et oublie `cover` (`.claude/CLAUDE.md`). La commande de remise à zéro fait les
  deux.
- **Ne pas casser le chargement des tests de bout en bout** — `load-dev-fixtures.sh`
  sert aujourd'hui à la CI et au harnais e2e. Le job des tests du backend passe au jeu de démo, le
  harnais reste sur `seed.sql` : `load-e2e-accounts.sh` refuse de continuer s'il
  ne trouve pas alice, bob et clara.
- **Les tests du backend tournent ensuite sur le jeu de démo** — un test qui lit
  « toutes les bibliothèques » sur une période ou un nombre d'élèves suit déjà
  les règles de `.claude/CLAUDE.md` (dates en 2054, désactivation des autres
  élèves) ; un test qui dépendait des 9 élèves ou des emprunts saisis à la main
  échouera, et c'est lui qu'il faut corriger, pas le jeu.
- **Un test qui dépend du jour réel ne prouve pas la relativité** — le scénario
  « à un jour d'écart » ne peut pas attendre le lendemain : le jour du chargement
  doit pouvoir être fixé par le test.
- **Le mot de passe d'un compte se stocke dans `auth_identity`**, haché en
  BCrypt (`e2e-accounts.sql` montre comment le faire en SQL avec `pgcrypto`).
