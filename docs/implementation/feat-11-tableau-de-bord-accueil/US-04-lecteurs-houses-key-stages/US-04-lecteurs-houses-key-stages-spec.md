# US-04 — Voir les grands lecteurs, les houses et les key stages sur une période

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Tableau de bord de la page d'accueil |
| **Statut** | approved 14/12/2026 |
| **Nature** | feature |
| **Dépend de** | [US-03](../US-03-livres-sur-une-periode/US-03-livres-sur-une-periode-spec.md) (le sélecteur de période et ses bornes) |
| **Bloque** | — |
| **Portée** | back + front |
| **Casse l'existant ?** | Non. |

---

## Story

**En tant que** bibliothécaire ou administrateur
**je veux** voir, sur la période choisie, les élèves qui empruntent le plus, et
le nombre d'emprunts par house et par key stage, rapporté à leur effectif
**afin de** repérer les grands lecteurs et de récompenser équitablement les
houses qui lisent le plus.

---

## Contexte

### Ce qu'un compte dit de l'élève

```java
// server/src/main/java/net/booksnap/domain/user/User.java
@Column(name = "is_active")
private Boolean isActive = Boolean.TRUE;
@Column(name = "role", nullable = false)
@Enumerated(EnumType.STRING)
private Role role = Role.user;
@Column(name = "key_stage")
@Enumerated(EnumType.STRING)
private KeyStage keyStage;
@Column(name = "house")
private String house;
```

`KeyStage` : `pre_school`, `ks_1` … `ks_5` (`server/.../book/KeyStage.java`),
affichés `Pre-school`, `KS-1` … `KS-5` (`web/src/features/user/account-options.js`,
`KEY_STAGES`). La house est un texte libre ; la liste des houses existantes est
déjà construite en ignorant la casse et les valeurs vides :

```java
// server/src/main/java/net/booksnap/domain/user/repository/UserRepository.java:94
@Query("""
        SELECT MIN(u.house) FROM User u
        WHERE TRIM(u.house) <> ''
        GROUP BY LOWER(u.house)
        ORDER BY MIN(u.house)
        """)
List<String> findDistinctHouses();
```

L'emprunt ne garde ni la house ni le key stage de l'élève au moment de
l'emprunt : `borrowing` ne porte que `user_id` (`Borrowing.java`).

### Les élèves ne sont rattachés à aucune bibliothèque

`users` n'a pas de `library_id` : le rattachement prévu n'est pas
construit ([backlog](../../../BACKLOG.md#rattachements-et-portée)).

### Les fixtures donnent une house au personnel

```sql
-- server/sql/seed.sql
-- Staff have no house, key stage or parent email.
('Alice',   'Martin',    'alice.martin@example.com',    'female', 'parent.martin@example.com',   'ks_2',       'Goya'),
('Bob',     'Johnson',   'bob.johnson@example.com',     'male',   'parent.johnson@example.com',  'ks_3',       'Velazquez'),
```

Alice et Bob deviennent administratrice et bibliothécaire dans le harnais de bout
en bout (`web/test/e2e/support/accounts.js`), mais gardent leur house et leur key
stage. Les houses des fixtures sont Dali, Goya, Picasso et Velazquez.

---

## Décisions et non-objectifs

Les décisions sur les périodes, sur l'emprunt qui compte dans la période où il a
commencé et sur l'exclusion du personnel sont dans le
[README](../README.md#décisions-valables-pour-toute-la-feature).

- **Ces trois classements ne concernent que les élèves** (rôle `user`), désignés
  par leur rôle, pas par l'absence de house : le personnel des fixtures en a une.
- **Top readers** : les 10 élèves qui ont le plus d'emprunts commencés dans la
  période et dans la bibliothèque choisie. Les ex aequo sont départagés par nom
  puis prénom. Un élève sans emprunt sur la période n'y figure pas. Afficher
  nommément les grands lecteurs est voulu : l'objectif est de les identifier, et
  la page est réservée au personnel.
- **Houses et key stages : le total et la moyenne par élève**, triés par la
  moyenne. Rejetés : le total seul (avantage la plus grande house) et la moyenne
  seule (cache l'activité réelle). Ex aequo : par total, puis par nom de house
  (ou ordre des key stages, de Pre-school à KS-5).
- **Toutes les houses et tous les key stages qui ont au moins un élève actif**
  sont listés, même à zéro emprunt : on ne tronque pas ceux qu'il faut
  encourager.
- **Un emprunt est attribué à la house et au key stage actuels de l'élève**, car
  l'emprunt ne garde pas ceux du jour de l'emprunt. Un élève qui change de house
  emporte ses emprunts passés.
- **Effectif** : les élèves **actifs** de la house (ou du key stage) dans toute
  l'école. Les emprunts d'un élève désactivé comptent dans le total de sa house et
  dans « Top readers », mais il ne compte pas dans l'effectif.
- **Une house sans élève actif n'est pas listée**, même si des élèves désactivés y
  ont emprunté : sa moyenne n'aurait pas de dénominateur.
- **Les houses se regroupent sans tenir compte de la casse**, comme la liste des
  houses existante (`findDistinctHouses`) ; une house vide ou blanche n'en est pas
  une.
- **Limite connue de la moyenne par bibliothèque** : quand une bibliothèque est
  choisie, les emprunts sont ceux de cette bibliothèque, mais l'effectif reste
  celui de toute l'école, faute de rattachement des élèves. La moyenne n'est
  exacte que pour « All libraries » ; elle le deviendra avec le rattachement.
- **La moyenne s'affiche avec une décimale** (« 3.7 », « 0.0 »).
- **Les emprunts d'un livre ou d'une copie supprimés depuis comptent** dans les
  trois classements : l'emprunt a eu lieu, et l'élève a lu le livre. Ces
  classements n'affichent aucun livre, donc rien de supprimé ne réapparaît.
  Contrairement aux listes d'US-03, qui écartent le livre supprimé. Décidé le
  2026-12-14, à la planification.
- **Confirmé à la relecture (2026-12-13)** : sans aucun élève actif ayant une house, la section
  affiche « No houses yet. ». Sans aucun élève actif ayant un key stage, « No key
  stages yet. ».

**Hors périmètre de cette story** : un classement par élève de toutes les
bibliothèques au-delà de 10 ; l'export des classements ; la house ou le key
stage au moment de l'emprunt (il faudrait les garder sur l'emprunt) ; une
récompense enregistrée dans l'application.

---

## Scénarios

Sauf mention contraire, aujourd'hui est le 2026-12-13, la période est « This
month », la bibliothèque « All libraries », et les élèves actifs sont : Clara
Dupont (KS-1, Picasso), Daniel Smith (KS-4, Dali), Emma Wilson (Pre-school, Goya),
Frank Brown (KS-2, Velazquez), Grace Taylor (KS-5, Picasso), Henry Anderson
(KS-3, Dali), Isla Thomas (KS-1, Goya).

### Scénario : les grands lecteurs sont classés par nombre d'emprunts

```gherkin
Given en décembre 2026, Clara a 3 emprunts, Daniel 5 et Emma 1
When Bob ouvre la page d'accueil
Then la section « Top readers » liste, dans cet ordre, « Daniel Smith » « KS-4 · Dali » 5, « Clara Dupont » « KS-1 · Picasso » 3, « Emma Wilson » « Pre-school · Goya » 1
```

### Scénario : à nombre égal, les grands lecteurs sont classés par nom

```gherkin
Given en décembre 2026, Henry Anderson et Isla Thomas ont chacun 2 emprunts
When Bob ouvre la page d'accueil
Then « Henry Anderson » précède « Isla Thomas » dans « Top readers »
```

### Scénario : « Top readers » s'arrête à 10 élèves

```gherkin
Given 12 élèves ont chacun au moins un emprunt en décembre 2026
When Bob ouvre la page d'accueil
Then « Top readers » liste 10 élèves
```

### Scénario : le personnel n'est pas compté parmi les lecteurs ni dans les houses

```gherkin
Given Bob, bibliothécaire avec la house Velazquez et le key stage KS-3, a 6 emprunts en décembre 2026
And Frank (Velazquez) en a 1
When Alice ouvre la page d'accueil
Then « Bob Johnson » ne figure pas dans « Top readers »
And la ligne « Velazquez » de « Houses » affiche 1 emprunt et 1 élève
And la ligne « KS-3 » de « Key stages » affiche 0 emprunt
```

### Scénario : un élève désactivé reste dans les classements mais pas dans l'effectif

```gherkin
Given Isla Thomas (Goya) a 4 emprunts en décembre 2026, puis son compte a été désactivé
And Emma Wilson (Goya) a 2 emprunts en décembre 2026
When Bob ouvre la page d'accueil
Then « Isla Thomas » figure dans « Top readers » avec 4
And la ligne « Goya » de « Houses » affiche « 6 » emprunts, « 1 » élève, « 6.0 » par élève
```

### Scénario : les houses sont classées par moyenne par élève

```gherkin
Given en décembre 2026, Clara et Grace (Picasso) ont 2 emprunts chacune, Daniel (Dali) en a 5 et Henry (Dali) 0
And Emma et Isla (Goya) en ont 1 chacune, Frank (Velazquez) 3
When Bob ouvre la page d'accueil
Then la section « Houses » a les colonnes « House », « Loans », « Students », « Per student »
And elle liste, dans cet ordre :
  | House     | Loans | Students | Per student |
  | Velazquez | 3     | 1        | 3.0         |
  | Dali      | 5     | 2        | 2.5         |
  | Picasso   | 4     | 2        | 2.0         |
  | Goya      | 2     | 2        | 1.0         |
```

### Scénario : à moyenne égale, la house au plus grand total passe d'abord

```gherkin
Given en décembre 2026, Dali a 4 emprunts pour 2 élèves et Velazquez 2 emprunts pour 1 élève
When Bob ouvre la page d'accueil
Then « Dali » précède « Velazquez » dans « Houses »
```

### Scénario : une house sans emprunt sur la période est listée à zéro

```gherkin
Given aucun élève de Goya n'a emprunté en décembre 2026
When Bob ouvre la page d'accueil
Then « Houses » contient la ligne « Goya », « 0 », « 2 », « 0.0 »
```

### Scénario : les houses écrites avec une casse différente sont une seule house

```gherkin
Given Frank a la house « Velazquez » et un nouvel élève actif, Leo Martin, la house « velazquez »
And chacun a 1 emprunt en décembre 2026
When Bob ouvre la page d'accueil
Then « Houses » contient une seule ligne pour Velazquez, avec « 2 » emprunts et « 2 » élèves
```

### Scénario : un élève sans house n'apparaît pas dans « Houses » mais reste un lecteur

```gherkin
Given un nouvel élève actif, Leo Martin, sans house et sans key stage, a 7 emprunts en décembre 2026
When Bob ouvre la page d'accueil
Then « Leo Martin » est premier de « Top readers », sans seconde ligne sous son nom
And ses emprunts ne comptent dans aucune ligne de « Houses » ni de « Key stages »
```

### Scénario : une house dont tous les élèves sont désactivés n'est pas listée

```gherkin
Given Frank est le seul élève de Velazquez, il a 2 emprunts en décembre 2026, puis son compte a été désactivé
When Bob ouvre la page d'accueil
Then « Houses » ne contient pas de ligne « Velazquez »
And « Frank Brown » figure dans « Top readers » avec 2
```

### Scénario : les key stages suivent la même règle que les houses

```gherkin
Given en décembre 2026, Clara et Isla (KS-1) ont 1 emprunt chacune, Daniel (KS-4) en a 4
When Bob ouvre la page d'accueil
Then la section « Key stages » a les colonnes « Key stage », « Loans », « Students », « Per student »
And sa première ligne est « KS-4 », « 4 », « 1 », « 4.0 »
And sa deuxième ligne est « KS-1 », « 2 », « 2 », « 1.0 »
And elle contient une ligne pour chacun de « Pre-school », « KS-2 », « KS-3 », « KS-5 », à « 0 »
```

### Scénario : à moyenne et total égaux, les key stages suivent l'ordre scolaire

```gherkin
Given aucun emprunt en décembre 2026
When Bob ouvre la page d'accueil
Then « Key stages » liste « Pre-school », « KS-1 », « KS-2 », « KS-3 », « KS-4 », « KS-5 » dans cet ordre
```

### Scénario : sur une bibliothèque, les emprunts sont filtrés mais l'effectif reste celui de l'école

```gherkin
Given en décembre 2026, Daniel (Dali) a 2 emprunts à Preschool et 1 à Primary
And Dali compte 2 élèves actifs
When Bob choisit « Primary »
Then « Top readers » liste « Daniel Smith » avec 1
And la ligne « Dali » de « Houses » affiche « 1 », « 2 », « 0.5 »
```

### Scénario : les prêts d'un livre supprimé comptent toujours pour leur lecteur

```gherkin
Given en décembre 2026, Clara (KS-1, Picasso) a 3 emprunts, dont 2 de « Sapiens »
And « Sapiens » a été supprimé depuis
When Bob ouvre la page d'accueil
Then « Clara Dupont » figure dans « Top readers » avec 3
And la ligne « Picasso » de « Houses » affiche « 3 » emprunts
And la ligne « KS-1 » de « Key stages » affiche « 3 » emprunts
```

### Scénario : changer de période recalcule les trois classements

```gherkin
Given Clara a 1 emprunt commencé le 2026-12-08 et Daniel 1 emprunt commencé le 2026-12-02
When Bob choisit « This week »
Then « Top readers » liste « Clara Dupont » seule
And la ligne « Dali » de « Houses » affiche « 0 »
```

### Scénario : sans emprunt sur la période, « Top readers » le dit

```gherkin
Given aucun emprunt en décembre 2026
When Bob ouvre la page d'accueil
Then « Top readers » affiche « No loans this month. »
And « Houses » liste chaque house à « 0 »
```

### Scénario : sans élève actif ayant une house, la section le dit

```gherkin
Given aucun élève actif n'a de house ni de key stage
When Bob ouvre la page d'accueil
Then « Houses » affiche « No houses yet. »
And « Key stages » affiche « No key stages yet. »
```

### Scénario : les classements d'élèves sont refusés à un élève

```gherkin
Given Clara, élève, est connectée
When elle demande les classements de lecteurs à l'API
Then la réponse est 403
```

---

## Critères d'acceptation

- [x] Chaque scénario a un test automatisé nommé `US-04: <titre du scénario en anglais>`
- [x] Les tests backend passent en entier (`./mvnw -q test` depuis `server/`), et
      les tests de bout en bout de cette story passent — les fichiers que nomme la
      carte des tests du plan (`npm run test:e2e -- <fichiers>` dans `web/`). La
      suite de bout en bout entière tourne une fois par feature, à `/pr`
- [x] `npm run lint` dans `web/` ne signale aucune nouvelle erreur
- [x] Un nouvel endpoint a son fichier `.bru` dans `server/API/<Controller>/` ; un
      endpoint dont le contrat change met à jour le sien
- [x] L'accès est réservé à `LIBRARIAN` et `ADMIN`, déclaré dans `SecurityConfig`
      et couvert par `ApiAuthorizationMatrixTest`
- [x] Les bornes de période sont celles d'US-03, calculées au même endroit : une
      seule définition de la semaine, du mois, du trimestre et de l'année scolaire
- [x] Le key stage est affiché avec les libellés de `KEY_STAGES`
- [x] Les commentaires du code sont en anglais et limités à ce que le code ne dit
      pas (`.claude/CLAUDE.md`)

---

## Vérification de bout en bout

**Préparation** : voir la [préparation commune](../README.md#préparation-commune-aux-vérifications).
Sur `booksnap_e2e`.

1. Se connecter comme Bob → « Top readers » affiche « No loans this month. ».
   « Houses » liste les quatre houses à « 0 » et « 0.0 ». « Key stages » liste les
   key stages des élèves des fixtures dans l'ordre scolaire, à « 0 ».
2. Prêter à Clara deux livres, et à Daniel Smith un livre ; se prêter aussi un
   livre à soi-même (Bob) → recharger : « Top readers » liste Clara (« KS-1 ·
   Picasso », 2) puis Daniel (1), sans Bob. « Houses » place Picasso en tête,
   puis Dali ; Velazquez reste à « 0 » malgré l'emprunt de Bob.
3. Comme Alice, dans Users, désactiver un élève de Picasso qui n'a pas d'emprunt
   en cours (Grace Taylor) → comme Bob, recharger l'accueil : la colonne
   « Students » de Picasso a baissé de 1 et sa moyenne a doublé.
4. Choisir « This week », puis « School year » → les trois classements se
   recalculent ; les cartes du haut ne changent pas de valeur.
5. Recharger (la période revient à « This month »), puis choisir « Primary » →
   « Top readers » affiche « No loans this month. », et les colonnes
   « Students » sont inchangées.

**Nettoyage** : rien ; `booksnap_e2e` est reconstruite à chaque exécution.

---

## Points de vigilance

- **Exclure le personnel par son rôle** : les fixtures donnent une house et un key
  stage à Alice et Bob. Un filtre sur « a une house » compterait leurs emprunts
  dans Goya et Velazquez.
- **L'effectif et les emprunts n'ont pas le même filtre** : l'effectif ne compte
  que les élèves actifs, alors que les emprunts comptent aussi ceux des élèves
  désactivés. Une jointure unique filtrée sur `is_active` perd des emprunts ;
  sans filtre, elle gonfle l'effectif.
- **Une house en minuscules n'est pas une autre house** : grouper par la valeur
  exacte de `users.house` dédouble « Velazquez » et « velazquez », alors que le
  formulaire de compte les présente déjà comme une seule
  (`findDistinctHouses`).
- **La division par zéro** : une house sans élève actif n'a pas de moyenne. Elle
  est exclue (voir Décisions), pas affichée à « 0.0 » ni à l'infini.
- **Ne pas filtrer `deleted_at` sur les emprunts** : la règle du projet veut ce
  filtre sur toute lecture de `book` ou `copy`, mais ici il retirerait des
  emprunts qui ont eu lieu (voir Décisions). Aucun livre n'est affiché, donc
  rien ne revient dans le catalogue.
- **`lifecycle_event` est en ajout seul** : les tests d'intégration qui créent des
  emprunts ou désactivent des comptes doivent annuler leurs écritures.
