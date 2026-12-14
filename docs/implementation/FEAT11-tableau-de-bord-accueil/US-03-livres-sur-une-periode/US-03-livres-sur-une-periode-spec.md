# US-03 — Voir les livres les plus et les moins empruntés sur une période

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Tableau de bord de la page d'accueil |
| **Statut** | approved 14/12/2026 (amendée) |
| **Nature** | feature |
| **Dépend de** | [US-01](../US-01-etat-des-lieux/US-01-etat-des-lieux-spec.md) (le tableau de bord, son sélecteur de bibliothèque) |
| **Bloque** | [US-04](../US-04-lecteurs-houses-key-stages/US-04-lecteurs-houses-key-stages-spec.md) (le sélecteur de période) |
| **Portée** | back + front |
| **Casse l'existant ?** | Non. |

---

## Story

**En tant que** bibliothécaire ou administrateur
**je veux** voir, sur la semaine, le mois, le trimestre ou l'année scolaire en
cours, les livres les plus empruntés et ceux qui le sont le moins
**afin de** savoir ce qui plaît, et quels livres dorment sur les étagères, pour
les mettre en avant ou les désherber.

---

## Contexte

### Aucune statistique d'emprunt n'existe

Aucun endpoint ni aucune requête ne compte les emprunts par livre ou par période.
Les emprunts se lisent un par un (`BorrowingRepository`), et la page Borrowings
ne montre que les emprunts en cours (`borrowingService.getActiveBorrowings`).

### Ce qu'un emprunt garde de son passé

```java
// server/src/main/java/net/booksnap/domain/borrowing/Borrowing.java
@ManyToOne @JoinColumn(name = "copy_id", nullable = false)
private Copy copy;
...
@Column(name = "start_date", nullable = false)
private LocalDate startDate;
```

Un emprunt n'est jamais supprimé ; il passe à `returned`, `overdue` ou `lost`
(`server/.../borrowing/Status.java`). Il reste lié à sa copie même quand celle-ci
est supprimée : la suppression est logique (`copy.deleted_at`,
`book.deleted_at`, `V9__soft_delete_book_and_copy.sql`).

### Les livres d'une bibliothèque

Un livre n'appartient à aucune bibliothèque ; il est présent dans une bibliothèque
par ses copies (glossaire, *Library*, *Copy*). Les fixtures ont 10 livres, tous
avec des copies dans `Preschool` seulement (`server/sql/seed.sql`).

### Aucun calendrier scolaire n'existe

Ni le schéma ni les règles de prêt (`V12__library_loan_rules.sql`) ne
connaissent de date de rentrée ou de trimestre scolaire. Le formatage de date du
frontend est `formatDate` (`2023-10-12` → `Oct 12, 2023`,
`web/src/utils/dateFormatter.js`).

---

## Décisions et non-objectifs

Les décisions sur les périodes, sur l'emprunt qui compte dans la période où il a
commencé et sur les copies possédées sont dans le
[README](../README.md#décisions-valables-pour-toute-la-feature).

- **Quatre périodes : « This week », « This month », « This quarter », « School
  year »**, « This month » par défaut. Le choix de période n'est pas mémorisé.
  Rejetées : « This week » par défaut (presque vide le lundi) et « School year »
  par défaut (bouge peu).
- **Bornes** : la semaine commence le lundi ; le trimestre est civil ; l'année
  scolaire commence le 1er septembre, celui de l'année en cours si l'on est en
  septembre ou après, sinon celui de l'année précédente. Toutes les périodes
  vont jusqu'à aujourd'hui inclus.
- **Most borrowed** : les 10 livres qui ont le plus d'emprunts commencés dans la
  période et dans la bibliothèque choisie. Les ex aequo sont départagés par
  titre. Un livre sans emprunt sur la période n'y figure pas.
- **Least borrowed compte les zéros** : la liste montre les 10 livres de la
  bibliothèque les moins empruntés sur la période, zéros compris. Elle est
  précédée du nombre de livres de la bibliothèque qui n'ont pas été empruntés
  sur la période. Les ex aequo sont départagés par ancienneté de sommeil : les
  livres jamais empruntés d'abord, puis la date du dernier emprunt (toutes
  périodes confondues), la plus ancienne d'abord, puis le titre. Rejetés : ignorer
  les zéros (les livres qui dorment sont justement ceux qui comptent) et une
  liste complète paginée (un écran de désherbage, autre besoin).
- **Un livre de la bibliothèque** a au moins une copie possédée dans la
  bibliothèque choisie (ni supprimée, ni `lost`, ni `removed`). Pour « All
  libraries », dans au moins une bibliothèque. C'est la condition pour figurer
  dans « Least borrowed ».
- **Les emprunts d'un livre** comptent les emprunts de toutes ses copies de la
  bibliothèque choisie, y compris les copies depuis supprimées, perdues ou
  retirées : ces emprunts ont eu lieu. Un **livre supprimé** ne figure dans
  aucune des deux listes.
- **« Last borrowed »** est la date de début du dernier emprunt du livre dans la
  bibliothèque choisie, toutes périodes confondues. Chaque ligne de « Least
  borrowed » porte « Last borrowed <date> » (format `formatDate`, « Mar 03,
  2024 ») ou « Never borrowed ».
- **Confirmé à la relecture (2026-12-13)** : une bibliothèque sans livre affiche « No books in
  this library. » sous « Least borrowed », sans la ligne « … books not borrowed … »
  (décidé le 2026-12-14 : « 0 books not borrowed » au-dessus de « No books » se
  contredirait).
- **Ajouté au parcours (2026-12-14)** : un titre « Most and least borrowed books », au
  niveau du sélecteur de période et en dehors des cartes, comme sur la maquette A.

**Hors périmètre de cette story** : les lecteurs, houses et key stages (US-04) ;
une courbe des emprunts dans le temps ; une période personnalisée (dates choisies
à la main) ; les vrais trimestres scolaires
([backlog](../../../BACKLOG.md#dates-de-lannée-scolaire)).

---

## Scénarios

Sauf mention contraire, aujourd'hui est le dimanche 2026-12-13, la bibliothèque
choisie est « All libraries », et seule `Preschool` a des copies.

### Scénario : la période par défaut est « This month »

```gherkin
Given Bob est connecté
When il ouvre la page d'accueil
Then un groupe « Period » propose « This week », « This month », « This quarter », « School year »
And « This month » est sélectionné
And le titre « Most and least borrowed books » est affiché sur la même ligne que le groupe « Period », en dehors des sections « Most borrowed » et « Least borrowed »
```

### Scénario : les livres les plus empruntés du mois sont classés par nombre d'emprunts

```gherkin
Given « The Hobbit » a 3 emprunts commencés en décembre 2026, « Sapiens » 1 et « Harry Potter » 2
When Bob ouvre la page d'accueil
Then la section « Most borrowed » liste, dans cet ordre, « The Hobbit » 3, « Harry Potter » 2, « Sapiens » 1
```

### Scénario : un emprunt compte dans la période où il a commencé

```gherkin
Given « Sapiens » a un emprunt commencé le 2026-11-28 et rendu le 2026-12-05
And aucun autre emprunt
When Bob ouvre la page d'accueil, sur « This month »
Then la section « Most borrowed » affiche « No loans this month. »
```

### Scénario : les emprunts rendus, en retard et perdus comptent

```gherkin
Given « The Hobbit » a, en décembre 2026, un emprunt borrowed, un returned, un overdue et un lost
When Bob ouvre la page d'accueil
Then « The Hobbit » apparaît dans « Most borrowed » avec 4
```

### Scénario : à nombre égal, les livres les plus empruntés sont classés par titre

```gherkin
Given « Sapiens » et « Harry Potter » ont chacun 2 emprunts en décembre 2026
When Bob ouvre la page d'accueil
Then « Harry Potter » précède « Sapiens » dans « Most borrowed »
```

### Scénario : « Most borrowed » s'arrête à 10 livres

```gherkin
Given 12 livres ont chacun au moins un emprunt en décembre 2026
When Bob ouvre la page d'accueil
Then « Most borrowed » liste 10 livres
```

### Scénario : changer de période recalcule les classements

```gherkin
Given « Sapiens » a 1 emprunt commencé le 2026-12-08 et « The Hobbit » 1 emprunt commencé le 2026-12-02
When Bob choisit « This week »
Then « Most borrowed » liste « Sapiens » seul
And le texte des périodes vides devient « No loans this week. »
```

### Scénario : chaque période a ses bornes

```gherkin
Given un emprunt de « Sapiens » commencé le 2026-09-01, et un emprunt de « The Hobbit » commencé le 2026-08-31
When Bob choisit « School year »
Then « Most borrowed » contient « Sapiens » et ne contient pas « The Hobbit »
When Bob choisit « This quarter »
Then « Most borrowed » affiche « No loans this quarter. »
```

### Scénario : en début d'année civile, l'année scolaire commence en septembre de l'année précédente

```gherkin
Given aujourd'hui est le 2027-02-10
And « Sapiens » a un emprunt commencé le 2026-10-05
When Bob choisit « School year »
Then « Sapiens » apparaît dans « Most borrowed » avec 1
```

### Scénario : la semaine commence le lundi

```gherkin
Given aujourd'hui est le lundi 2026-12-14
And « Sapiens » a un emprunt commencé le 2026-12-14 et « The Hobbit » un emprunt commencé le 2026-12-13
When Bob choisit « This week »
Then « Most borrowed » liste « Sapiens » seul
```

### Scénario : « Least borrowed » annonce le nombre de livres non empruntés et les liste d'abord

```gherkin
Given la bibliothèque compte 10 livres
And « The Hobbit » a 3 emprunts en décembre 2026, « Sapiens » 1, et les 8 autres aucun
When Bob ouvre la page d'accueil
Then la section « Least borrowed » affiche « 8 books not borrowed this month »
And elle liste 10 livres, les 8 non empruntés d'abord, avec 0, puis « Sapiens » 1, puis « The Hobbit » 3
```

### Scénario : parmi les livres non empruntés, ceux qui dorment depuis le plus longtemps passent d'abord

```gherkin
Given « Life on Earth » n'a jamais été emprunté
And le dernier emprunt de « Sapiens » a commencé le 2024-03-03
And le dernier emprunt de « The Hobbit » a commencé le 2026-10-15
And aucun des trois n'a d'emprunt en décembre 2026
When Bob ouvre la page d'accueil
Then « Least borrowed » les liste dans l'ordre « Life on Earth », « Sapiens », « The Hobbit »
And « Life on Earth » porte « Never borrowed »
And « Sapiens » porte « Last borrowed Mar 03, 2024 »
And « The Hobbit » porte « Last borrowed Oct 15, 2026 »
```

### Scénario : un seul livre non emprunté s'annonce au singulier

```gherkin
Given la bibliothèque compte 10 livres, dont 9 empruntés en décembre 2026
When Bob ouvre la page d'accueil
Then « Least borrowed » affiche « 1 book not borrowed this month »
```

### Scénario : un livre sans copie possédée dans la bibliothèque n'est pas parmi les moins empruntés

```gherkin
Given « Seventeen Equations » n'a qu'une copie dans Preschool, et elle est lost
When Bob choisit « Preschool »
Then « Seventeen Equations » ne figure pas dans « Least borrowed »
And il n'est pas compté dans « books not borrowed this month »
```

### Scénario : les emprunts d'une copie supprimée comptent pour son livre

```gherkin
Given « The Hobbit » a 2 emprunts en décembre 2026 sur une copie qui a été supprimée depuis, et 1 sur une autre copie
When Bob ouvre la page d'accueil
Then « The Hobbit » apparaît dans « Most borrowed » avec 3
```

### Scénario : un livre supprimé ne figure dans aucune liste

```gherkin
Given « Sapiens » a 5 emprunts en décembre 2026, puis le livre a été supprimé
When Bob ouvre la page d'accueil
Then « Sapiens » ne figure ni dans « Most borrowed » ni dans « Least borrowed »
```

### Scénario : le choix de bibliothèque filtre les deux listes

```gherkin
Given « The Hobbit » a 2 emprunts en décembre 2026 sur des copies de Preschool, et 1 sur une copie de Primary
And « Sapiens » n'a une copie qu'à Primary, empruntée 1 fois en décembre 2026
When Bob choisit « Primary »
Then « Most borrowed » liste « Sapiens » 1 et « The Hobbit » 1
And « Least borrowed » ne contient que les livres qui ont une copie possédée à Primary
When Bob choisit « All libraries »
Then « The Hobbit » apparaît dans « Most borrowed » avec 3
```

### Scénario : une bibliothèque sans livre le dit

```gherkin
Given la bibliothèque « Annex » n'a aucune copie
When Bob choisit « Annex »
Then « Most borrowed » affiche « No loans this month. »
And « Least borrowed » affiche « No books in this library. »
And « Least borrowed » n'affiche pas de ligne « … books not borrowed this month »
```

### Scénario : changer de période ne change pas les compteurs ni les retards

```gherkin
Given la carte « On loan now » affiche 3 et la section « Overdue loans (1) »
When Bob choisit « School year »
Then la carte « On loan now » affiche toujours 3
And la section des retards est toujours « Overdue loans (1) »
```

### Scénario : le choix de période n'est pas mémorisé

```gherkin
Given Bob a choisi « School year »
When il recharge la page d'accueil
Then « This month » est sélectionné
```

### Scénario : les statistiques sont refusées à un élève

```gherkin
Given Clara, élève, est connectée
When elle demande les statistiques de livres à l'API
Then la réponse est 403
```

---

## Critères d'acceptation

- [x] Chaque scénario a un test automatisé nommé `US-03: <titre du scénario en anglais>`
- [x] Les tests backend passent en entier (`./mvnw -q test` depuis `server/`), et
      les tests de bout en bout de cette story passent — les fichiers que nomme la
      carte des tests du plan (`npm run test:e2e -- <fichiers>` dans `web/`). La
      suite de bout en bout entière tourne une fois par feature, à `/pr`
- [x] `npm run lint` dans `web/` ne signale aucune nouvelle erreur
- [x] Un nouvel endpoint a son fichier `.bru` dans `server/API/<Controller>/`
- [x] L'accès est réservé à `LIBRARIAN` et `ADMIN`, déclaré dans `SecurityConfig`
      et couvert par `ApiAuthorizationMatrixTest`
- [x] La période est choisie par son nom (semaine, mois, trimestre, année
      scolaire) ; ses bornes sont calculées par le serveur, jamais envoyées par le
      client. Une période inconnue renvoie 400
- [x] Le calcul des bornes de période est testé indépendamment du jour où la suite
      tourne
- [x] Aucune migration, sauf un index si le plan le juge nécessaire, et alors dans
      une nouvelle `V<n>__….sql` ; le backend démarre avec `ddl-auto=validate`
- [x] Les commentaires du code sont en anglais et limités à ce que le code ne dit
      pas (`.claude/CLAUDE.md`)

---

## Vérification de bout en bout

**Préparation** : voir la [préparation commune](../README.md#préparation-commune-aux-vérifications).
Sur `booksnap_e2e`.

1. Se connecter comme Bob → le titre « Most and least borrowed books » est affiché
   à côté du sélecteur de période, et « This month » est sélectionné. « Most borrowed »
   affiche « No loans this month. ». « Least borrowed » affiche « 10 books not
   borrowed this month » et liste les 10 livres des fixtures, tous « Never
   borrowed ».
2. Prêter puis rendre une copie de « The Hobbit » deux fois, et prêter une copie
   de « Sapiens » une fois → recharger : « Most borrowed » liste « The Hobbit » 2
   puis « Sapiens » 1. « Least borrowed » affiche « 8 books not borrowed this
   month », les 8 autres d'abord, puis « Sapiens » et « The Hobbit ».
3. Dans le shell de la base, reculer la date de début de l'emprunt de « Sapiens »
   au 2 septembre de l'année scolaire en cours → recharger : « Sapiens » a quitté
   « Most borrowed ». Choisir « School year » → « Sapiens » y est revenu avec 1.
4. Choisir « Primary » → « Most borrowed » affiche « No loans this school year. »
   et « Least borrowed » affiche « No books in this library. », sans ligne
   « … books not borrowed … ». Les cartes du
   haut n'ont pas bougé de valeur entre « This month » et « School year ».
5. Recharger → « This month » et « All libraries » sont de nouveau sélectionnés.

**Nettoyage** : rien ; `booksnap_e2e` est reconstruite à chaque exécution.

---

## Points de vigilance

- **Ne pas tester avec `LocalDate.now()` en dur** : le scénario de la semaine ne
  passe qu'un lundi, celui de l'année scolaire change de résultat au 1er
  septembre. Le jour doit pouvoir être fixé par le test.
- **« Least borrowed » n'est pas « Most borrowed » à l'envers** : les livres sans
  emprunt n'ont aucune ligne dans `borrowing`. Un comptage qui part des emprunts
  les perd tous, alors que ce sont eux qui comptent. Il faut partir des livres de
  la bibliothèque.
- **Deux définitions de « la bibliothèque » se croisent** : un livre figure dans
  « Least borrowed » s'il a une copie **possédée** à la bibliothèque, mais ses
  emprunts se comptent sur **toutes** ses copies de la bibliothèque, perdues et
  supprimées comprises. Un filtre `deleted_at IS NULL` appliqué aux emprunts
  ferait disparaître des emprunts qui ont eu lieu.
- **Fuseau horaire** : `borrowing.start_date` est une `LocalDate`. Les bornes de
  période sont des dates, pas des instants ; ne pas les convertir en
  `LocalDateTime` à minuit UTC.
- **`lifecycle_event` est en ajout seul** : les tests d'intégration qui créent des
  emprunts doivent annuler leurs écritures (voir les conventions).
