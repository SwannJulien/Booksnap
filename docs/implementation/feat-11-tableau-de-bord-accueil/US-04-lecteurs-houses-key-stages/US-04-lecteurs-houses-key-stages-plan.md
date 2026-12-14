# US-04 — Plan d'implémentation

[← Spec](US-04-lecteurs-houses-key-stages-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin à travers le
> code tel qu'il était le 2026-12-14, et peut être supprimé une fois la story livrée.
> Révisé le 2026-12-14 après l'amendement de la spec sur les livres supprimés.

## État des lieux

US-01 à US-03 sont livrées (`cb212f0`). Ce qui existe et que cette story réutilise :

- **Les bornes de période** : `StatisticsPeriod.startOn(LocalDate today)`
  (`server/.../domain/dashboard/StatisticsPeriod.java`), l'horloge injectable
  `ClockConfig.clock()`, et le motif de `DashboardServiceImpl.getBookStatistics` :
  `requireKnownLibrary`, `LocalDate.now(clock)`, `period.startOn(today)`, puis des
  requêtes `BETWEEN :from AND :to`. Aucune date n'est à recalculer.
- **Le contrôleur** `DashboardController` : un endpoint par section du tableau de
  bord, `@RequestParam(defaultValue = "month") StatisticsPeriod period` (un `period`
  inconnu donne 400 par `handleArgumentTypeMismatch`).
- **La sécurité** : une ligne par endpoint dans `SecurityConfig` (l. 231-234), une
  ligne par endpoint dans `ApiAuthorizationMatrixTest.permissionMatrix()`.
- **Le front** : `home-view` a déjà le sélecteur de période (`_period`, groupe
  « Period ») et le sélecteur de bibliothèque (`_libraryId`) ; chaque section est une
  `Task` de `@lit/task` créée pour le personnel seulement. `periodPhrase(period)`
  (`web/src/features/dashboard/statistics-period.js`) donne « this month »…
- **La seconde ligne « KS-1 · Picasso »** est calculée par `borrowerDetails`, fonction
  privée de `overdue-loans-bks.js`, avec les libellés `KEY_STAGES`
  (`web/src/features/user/account-options.js`).
- **Les tests** : `DashboardTest` (intégration, base de dev, `@Transactional`,
  `@MockitoBean Clock` + helper `today(…)`, helpers `createLibrary`, `createBook`,
  `copyOf`, `borrow`) ; `web/test/e2e/dashboard.spec.js` et
  `web/test/e2e/support/dashboard-fixtures.js` (`createLibrary`, `insertCopy`,
  `insertBorrowing`, `createUser`, `userIdByEmail`).

Ce qui manque : tout le reste — aucune requête ne compte les emprunts par élève, par
house ou par key stage.

Ce que le code dit et que la spec ne dit pas :

- `users.is_active` est nullable ; le code traite `NULL` comme désactivé
  (`UserRepository.findMatching`, Javadoc l. 36). « Élève actif » = `u.isActive = true`.
- Le `key_stage` de PostgreSQL est un enum dont l'ordre de déclaration est
  `pre_school, ks_1 … ks_5` (`\dT+ key_stage`) : `ORDER BY u.keyStage` donne l'ordre
  scolaire, comme l'ordre de `KeyStage` en Java.
- Les houses sont déjà trimées à l'écriture (`AccountFieldRules.blankToNull`) ;
  grouper par `LOWER(u.house)` en excluant `TRIM(u.house) = ''`, comme
  `findDistinctHouses`, suffit.
- La base de dev compte 9 élèves actifs, répartis dans Dali, Goya, Picasso, Velazquez
  et dans les six key stages. L'effectif des houses et des key stages étant celui de
  toute l'école, un test d'intégration ne maîtrise l'effectif qu'en désactivant tous
  les élèves dans sa transaction (annulée). Sur `booksnap_e2e`, d'autres specs créent
  des élèves : l'effectif d'une house n'y est stable que pour une house au nom unique,
  et celui d'un key stage ne l'est jamais.

---

## Choix de conception

Aucun. Le nouvel endpoint suit le motif « un endpoint par section » ; la réponse est
neuve et n'a encore aucun consommateur que le front de cette story ; l'extraction de
`borrowerDetails` reste interne à la feature.

---

## Carte des tests

Autonome : `build` remet cette section seule à l'agent qui écrit les tests.

**Contrat de l'endpoint** (créé à l'étape 3) :
`GET /api/v1/dashboard/reader-statistics?period=<week|month|quarter|school_year>&libraryId=<id>`
(`period` vaut `month` par défaut, `libraryId` facultatif = toutes les bibliothèques ;
bibliothèque inconnue → 404). Réponse :

```json
{
  "topReaders": [{ "userId": 12, "firstName": "Daniel", "lastName": "Smith",
                   "keyStage": "ks_4", "house": "Dali", "loans": 5 }],
  "houses":     [{ "house": "Velazquez", "loans": 3, "students": 1 }],
  "keyStages":  [{ "keyStage": "ks_4", "loans": 4, "students": 1 }]
}
```

Les trois listes arrivent triées dans l'ordre d'affichage. La moyenne par élève n'est
pas dans la réponse : le front l'affiche (`loans / students`, une décimale).

**Écran** (créé aux étapes 6-7), sur la page d'accueil, sous « Most borrowed » /
« Least borrowed » :

- région `getByRole('region', { name: 'Top readers', exact: true })` : une liste
  `<ol>` ; chaque `listitem` contient `.reader-name` (« Daniel Smith »),
  `.reader-details` (« KS-4 · Dali » — absent quand l'élève n'a ni key stage ni
  house) et `.loan-count`. Sans emprunt : le texte « No loans this month. » (la
  phrase suit la période : « No loans this week. »…).
- région `name: 'Houses'` : un `<table>`, en-têtes `columnheader` « House »,
  « Loans », « Students », « Per student » ; lignes `tbody tr`, cellules `td` dans cet
  ordre. Sans ligne : le texte « No houses yet. » et pas de `table`.
- région `name: 'Key stages'` : idem avec « Key stage » en première colonne (libellés
  « Pre-school », « KS-1 »…), et « No key stages yet. ».

**Intégration** — `server/src/test/java/net/booksnap/domain/dashboard/api/DashboardTest.java`.
Helpers à ajouter dans la classe, à côté des existants :

- `long student(String firstName, String lastName, String keyStage, String house)` —
  `INSERT INTO users (first_name, last_name, email, key_stage, house)` avec
  `?::key_stage`, email unique (`suffix` + UUID) ; rôle `user`, actif par défaut.
  `keyStage` et `house` acceptent `null`.
- `long staff(String firstName, String lastName, String keyStage, String house)` — idem
  avec `role = 'librarian'::user_role`.
- `void deactivate(long userId)` — `UPDATE users SET is_active = false WHERE id = ?`.
- `void onlyTestStudentsAreActive()` — `UPDATE users SET is_active = false WHERE role = 'user'`,
  à appeler **avant** de créer les élèves du test : la base de dev a 9 élèves actifs
  dans les mêmes houses et key stages, et l'effectif se compte sur toute l'école.
  La transaction du test annule tout.
- `void loans(long userId, long copyId, int count, String startDate)` — `count`
  emprunts `returned` de `userId` sur `copyId`, commencés à `startDate` (plusieurs
  emprunts `returned` peuvent partager une copie ; deux `borrowed` non).
- `JsonNode readerStatistics(String period, Long libraryId)` — comme
  `bookStatistics`, sur `/api/v1/dashboard/reader-statistics`.

Chaque test qui appelle `reader-statistics` fixe le jour par `today(…)` (sinon 500 :
l'horloge est un mock). Les tests « toutes bibliothèques » datent tout en **2054**
(`today("2054-12-13")`, un dimanche comme le 2026-12-13) : la base de dev a de vrais
emprunts en 2026. La population par défaut de la spec (Clara Dupont KS-1 Picasso,
Daniel Smith KS-4 Dali, Emma Wilson Pre-school Goya, Frank Brown KS-2 Velazquez, Grace
Taylor KS-5 Picasso, Henry Anderson KS-3 Dali, Isla Thomas KS-1 Goya) se crée par
`onlyTestStudentsAreActive()` puis `student(…)` ×7, sur une bibliothèque `createLibrary()`
et une copie `copyOf(createBook(…), library)`.

**Bout en bout** — `web/test/e2e/dashboard.spec.js`, avec
`web/test/e2e/support/dashboard-fixtures.js` (`createLibrary`, `insertCopy`,
`insertBorrowing` avec `userId`/`startDate: 'current_date'`, `createUser`,
`userIdByEmail`) et `signIn`/`ACCOUNTS`. Chaque test crée sa bibliothèque (nom sans
« Preschool » ni « Primary ») et la choisit dans le sélecteur : les emprunts y sont
maîtrisés. Une house dont le test lit l'effectif porte un nom unique
(`` `Velazquez ${randomUUID().slice(0, 8)}` ``).

| Scénario | Niveau | Fichier de test | Pilote | Préparation |
|---|---|---|---|---|
| les grands lecteurs sont classés par nombre d'emprunts | bout en bout | `web/test/e2e/dashboard.spec.js` | `/` comme Bob, sélecteur « Library » ; région « Top readers » : `.reader-name`, `.reader-details`, `.loan-count` | bibliothèque créée ; Clara, Daniel, Emma des fixtures (`userIdByEmail`) ; 3, 5 et 1 emprunts `returned` commencés `current_date` sur des copies de la bibliothèque |
| à nombre égal, les grands lecteurs sont classés par nom | intégration | `DashboardTest.java` | `GET /api/v1/dashboard/reader-statistics?period=month&libraryId=` ; ordre de `topReaders[].userId` | `today("2026-12-13")`, bibliothèque créée, Henry Anderson et Isla Thomas créés par `student`, 2 emprunts chacun en décembre 2026 |
| « Top readers » s'arrête à 10 élèves | intégration | `DashboardTest.java` | idem ; taille de `topReaders` | `today("2026-12-13")`, bibliothèque créée, 12 élèves avec 1 emprunt chacun |
| le personnel n'est pas compté parmi les lecteurs ni dans les houses | intégration | `DashboardTest.java` | `reader-statistics?period=month` sans `libraryId`, comme admin (`roles("ADMIN")`) ; `topReaders`, `houses`, `keyStages` | `today("2054-12-13")`, `onlyTestStudentsAreActive()`, population par défaut ; `staff("Bob","Johnson","ks_3","Velazquez")` avec 6 emprunts, Frank 1, en décembre 2054 → Bob absent de `topReaders`, Velazquez `loans` 1 `students` 1, `ks_3` `loans` 0 |
| un élève désactivé reste dans les classements mais pas dans l'effectif | intégration | `DashboardTest.java` | `reader-statistics?period=month` sans `libraryId` | `today("2054-12-13")`, `onlyTestStudentsAreActive()`, population par défaut ; Isla 4 emprunts puis `deactivate(isla)`, Emma 2 → Isla dans `topReaders` avec 4 ; Goya `loans` 6 `students` 1 |
| les houses sont classées par moyenne par élève | intégration + bout en bout | `DashboardTest.java` ; `web/test/e2e/dashboard.spec.js` | intégration : ordre et valeurs de `houses[]` ; bout en bout : région « Houses », en-têtes et 4 premières lignes `tbody tr` (« Per student » « 3.0 », « 2.5 », « 2.0 », « 1.0 ») | intégration : `today("2054-12-13")`, `onlyTestStudentsAreActive()`, population par défaut, emprunts de la spec. Bout en bout : bibliothèque créée, 7 élèves créés par `createUser` dans 4 houses au nom unique (même répartition que la spec), emprunts `current_date` dans la bibliothèque ; les houses des fixtures sont à 0 emprunt sur cette bibliothèque et viennent après |
| à moyenne égale, la house au plus grand total passe d'abord | intégration | `DashboardTest.java` | ordre de `houses[].house` | `today("2054-12-13")`, `onlyTestStudentsAreActive()`, population par défaut ; Daniel 2 + Henry 2 (Dali 4/2), Frank 2 (Velazquez 2/1) |
| une house sans emprunt sur la période est listée à zéro | intégration | `DashboardTest.java` | ligne Goya de `houses` : `loans` 0, `students` 2 | `today("2054-12-13")`, `onlyTestStudentsAreActive()`, population par défaut, un emprunt de Clara seulement |
| les houses écrites avec une casse différente sont une seule house | intégration | `DashboardTest.java` | `houses` ne contient qu'une ligne dont `house` vaut « Velazquez » sans tenir compte de la casse, `loans` 2, `students` 2 | `today("2054-12-13")`, `onlyTestStudentsAreActive()`, population par défaut + `student("Leo","Martin",null,"velazquez")` ; Frank et Leo 1 emprunt chacun |
| un élève sans house n'apparaît pas dans « Houses » mais reste un lecteur | bout en bout | `web/test/e2e/dashboard.spec.js` | région « Top readers » : 1er `listitem` « Leo Martin », sans `.reader-details` ; toutes les cellules « Loans » (2e `td`) des régions « Houses » et « Key stages » valent « 0 » | bibliothèque créée ; `createUser({ firstName: 'Leo', lastName: 'Martin' })` (sans house ni key stage), 7 emprunts `current_date` dans la bibliothèque |
| une house dont tous les élèves sont désactivés n'est pas listée | intégration | `DashboardTest.java` | `houses` sans ligne Velazquez ; Frank dans `topReaders` avec 2 | `today("2054-12-13")`, `onlyTestStudentsAreActive()`, population par défaut ; Frank 2 emprunts puis `deactivate(frank)` |
| les key stages suivent la même règle que les houses | intégration + bout en bout | `DashboardTest.java` ; `web/test/e2e/dashboard.spec.js` | intégration : `keyStages[0]` = `ks_4`/4/1, `keyStages[1]` = `ks_1`/2/2, puis `pre_school`, `ks_2`, `ks_3`, `ks_5` à 0 ; bout en bout : région « Key stages », en-têtes « Key stage », « Loans », « Students », « Per student », et une ligne Daniel `KS-4` « 4 » en tête (bibliothèque créée, Daniel 4 emprunts, Clara et Isla 1) — sans asserter « Students » ni « Per student », l'effectif d'un key stage n'étant pas stable sur `booksnap_e2e` | intégration : `today("2054-12-13")`, `onlyTestStudentsAreActive()`, population par défaut. Bout en bout : Clara, Isla, Daniel des fixtures |
| à moyenne et total égaux, les key stages suivent l'ordre scolaire | intégration | `DashboardTest.java` | ordre de `keyStages[].keyStage` = `pre_school, ks_1 … ks_5` | `today("2054-12-13")`, `onlyTestStudentsAreActive()`, un élève actif par key stage, aucun emprunt |
| sur une bibliothèque, les emprunts sont filtrés mais l'effectif reste celui de l'école | intégration | `DashboardTest.java` | `reader-statistics?period=month&libraryId=<B>` : Daniel 1 dans `topReaders` ; Dali `loans` 1, `students` 2 | `today("2054-12-13")`, `onlyTestStudentsAreActive()`, population par défaut, deux bibliothèques créées ; Daniel 2 emprunts dans A, 1 dans B |
| les prêts d'un livre supprimé comptent toujours pour leur lecteur | intégration | `DashboardTest.java` | `reader-statistics?period=month` sans `libraryId` : Clara dans `topReaders` avec `loans` 3 ; ligne `Picasso` de `houses` `loans` 3 ; ligne `ks_1` de `keyStages` `loans` 3 | `today("2054-12-13")`, `onlyTestStudentsAreActive()`, population par défaut, bibliothèque créée ; `sapiens = createBook(…)` avec une copie, Clara 2 emprunts dessus en décembre 2054 et 1 sur la copie d'un autre livre ; puis `jdbcTemplate.update("UPDATE book SET deleted_at = now() WHERE id = ?", sapiens)` (comme le test US-03 qui supprime Sapiens) — supprimer aussi sa copie (`UPDATE copy SET deleted_at = now()`) couvre la copie supprimée de la même décision |
| changer de période recalcule les trois classements | intégration + bout en bout | `DashboardTest.java` ; `web/test/e2e/dashboard.spec.js` | intégration : `period=week` → `topReaders` = Clara seule ; Dali `loans` 0. Bout en bout : bibliothèque vide créée, bouton « This week » du groupe « Period » → « Top readers » affiche « No loans this week. » | intégration : `today("2026-12-13")`, bibliothèque créée, élèves créés, Clara 1 emprunt le 2026-12-08, Daniel 1 le 2026-12-02 (pour la ligne Dali, `onlyTestStudentsAreActive()` et dater en 2054 : 2054-12-08 / 2054-12-02 avec `today("2054-12-13")`) |
| sans emprunt sur la période, « Top readers » le dit | bout en bout | `web/test/e2e/dashboard.spec.js` | région « Top readers » : « No loans this month. » ; région « Houses » : au moins une ligne, toutes les cellules « Loans » à « 0 » | bibliothèque vide créée et choisie |
| sans élève actif ayant une house, la section le dit | intégration + bout en bout | `DashboardTest.java` ; `web/test/e2e/dashboard.spec.js` | intégration : `houses` et `keyStages` vides. Bout en bout : `page.route('**/api/v1/dashboard/reader-statistics*', …)` répond `{"topReaders":[],"houses":[],"keyStages":[]}` → « No houses yet. » dans « Houses », « No key stages yet. » dans « Key stages », sans `table` | intégration : `today("2054-12-13")`, `onlyTestStudentsAreActive()`, un élève actif sans house ni key stage. Bout en bout : Bob, stub de la route avant `page.goto('/')` (comme « US-01: the figures cannot be loaded ») |
| les classements d'élèves sont refusés à un élève | intégration | `DashboardTest.java` | `GET /api/v1/dashboard/reader-statistics` avec `user(…).roles("USER")` → 403 | aucune |

Les titres anglais suivent la convention `US-04: <title>` (par exemple
`US-04: top readers are ranked by number of loans`). Quand un scénario a deux
tests, les deux portent le même titre.

### Tests existants que cette story change

| Test | Affirme aujourd'hui | Remplacé par |
|---|---|---|
| `server/src/test/java/net/booksnap/config/ApiAuthorizationMatrixTest.java` — `permissionMatrix()` | 52 lignes ; aucune pour `reader-statistics` | ajouter `Arguments.of(HttpMethod.GET, "/api/v1/dashboard/reader-statistics", STAFF)` après `book-statistics` (critère « couvert par `ApiAuthorizationMatrixTest` », scénario « les classements d'élèves sont refusés à un élève »). La Javadoc annonce « The 50 business endpoints » alors qu'il y en a déjà 52 : la passer à 53. |

Aucun test existant n'affirme un comportement que cette story change. Les tests US-02
de `dashboard.spec.js` sur `.borrower-details` doivent rester verts après l'étape 5
(extraction de `borrowerDetails`) ; ils ne sont pas à réécrire.

### Non automatisé

Aucun.

---

## Étapes

### 1. Les DTO de la réponse

Dans `server/src/main/java/net/booksnap/domain/dashboard/api/dto/`, un fichier par
record, comme `MostBorrowedBook` :

```java
public record TopReader(Long userId, String firstName, String lastName,
                        KeyStage keyStage, String house, long loans) {}
public record HouseStatistics(String house, long loans, long students) {}
public record KeyStageStatistics(KeyStage keyStage, long loans, long students) {}
public record ReaderStatisticsResponse(List<TopReader> topReaders,
                                       List<HouseStatistics> houses,
                                       List<KeyStageStatistics> keyStages) {}
```

`KeyStage` est `net.booksnap.domain.book.KeyStage` (déjà utilisé par
`OverdueLoansResponse.Borrower`).

### 2. Les trois requêtes

**Grands lecteurs** — `BorrowingRepository.findTopReaders`, à côté de
`findMostBorrowedBooks` :

```java
@Query("""
        SELECT new net.booksnap.domain.dashboard.api.dto.TopReader(
            u.id, u.firstName, u.lastName, u.keyStage, u.house, count(b))
        FROM Borrowing b JOIN b.user u JOIN b.copy c
        WHERE u.role = :student
          AND b.startDate BETWEEN :from AND :to
          AND (:libraryId IS NULL OR c.library.id = :libraryId)
        GROUP BY u.id, u.firstName, u.lastName, u.keyStage, u.house
        ORDER BY count(b) DESC, LOWER(u.lastName), LOWER(u.firstName), u.id
        """)
List<TopReader> findTopReaders(@Param("student") Role student, @Param("from") LocalDate from,
                               @Param("to") LocalDate to, @Param("libraryId") Long libraryId, Limit limit);
```

Pas de filtre sur `u.isActive` (un élève désactivé reste un lecteur), ni sur
`c.deletedAt` ni sur le `deletedAt` du livre : la spec veut que les emprunts d'un livre
ou d'une copie supprimés comptent dans les trois classements (Décisions). C'est
l'inverse de `findMostBorrowedBooks` juste au-dessus, qui filtre `bk.deletedAt IS NULL`
— ne pas recopier cette ligne, et ne pas joindre `c.book` du tout : aucune des trois
requêtes n'en a besoin. Un commentaire d'une ligne au-dessus de `findTopReaders`, et un
au-dessus de `findHouseStatistics`, dit pourquoi `deletedAt` n'est pas filtré (la règle
du `CLAUDE.md` le demande sur toute lecture de `book` ou `copy`), comme celui de
`findMostBorrowedBooks` :
`// No deletedAt filter: loans of a book or copy since deleted still happened, and no book is shown`.

**Houses** — `UserRepository.findHouseStatistics`. L'effectif et les emprunts n'ont
pas le même filtre : partir des élèves (tous, actifs ou non), joindre leurs emprunts
de la période, puis la copie seulement si elle est dans la bibliothèque choisie ;
compter les copies jointes pour les emprunts et les élèves actifs distincts pour
l'effectif :

```java
@Query("""
        SELECT new net.booksnap.domain.dashboard.api.dto.HouseStatistics(
            MIN(u.house), count(c), count(DISTINCT CASE WHEN u.isActive = true THEN u.id END))
        FROM User u
        LEFT JOIN Borrowing b ON b.user = u AND b.startDate BETWEEN :from AND :to
        LEFT JOIN Copy c ON c = b.copy AND (:libraryId IS NULL OR c.library.id = :libraryId)
        WHERE u.role = :student AND TRIM(u.house) <> ''
        GROUP BY LOWER(u.house)
        HAVING count(DISTINCT CASE WHEN u.isActive = true THEN u.id END) > 0
        ORDER BY count(c) * 1.0 / count(DISTINCT CASE WHEN u.isActive = true THEN u.id END) DESC,
                 count(c) DESC, LOWER(MIN(u.house))
        """)
List<HouseStatistics> findHouseStatistics(@Param("student") Role student, @Param("from") LocalDate from,
                                          @Param("to") LocalDate to, @Param("libraryId") Long libraryId);
```

**Key stages** — `UserRepository.findKeyStageStatistics`, même requête avec
`u.keyStage` au lieu de la house : `WHERE u.role = :student AND u.keyStage IS NOT NULL`,
`GROUP BY u.keyStage`, tri final `u.keyStage` (ordre de l'enum PostgreSQL = ordre
scolaire).

Pièges sur cette étape :

- **`count(c)`, pas `count(b)`** : un emprunt d'une autre bibliothèque a un `b` mais
  pas de `c` ; `count(b)` le compterait.
- **Le personnel est exclu par `u.role = :student`** (`Role.user`), jamais par
  `house IS NOT NULL` : Alice et Bob ont une house dans les fixtures.
- **`u.isActive = true`**, pas `<> false` : `is_active` est nullable et `NULL` vaut
  désactivé dans le reste du code.
- **La moyenne en `* 1.0`** : sans elle, la division d'entiers tronque (5/2 = 2) et
  classe Dali avec Picasso. Deux moyennes rationnelles égales donnent le même
  quotient, le départage par total s'applique donc bien à 4/2 contre 2/1.

### 3. Le service et l'endpoint

- `DashboardService.getReaderStatistics(StatisticsPeriod period, Long libraryId)`.
- `DashboardServiceImpl` : injecter `UserRepository` ; constante
  `READERS_SHOWN = 10` ; même corps que `getBookStatistics` (`requireKnownLibrary`,
  `today`, `from = period.startOn(today)`), puis les trois requêtes avec `Role.user`.
  Aucune autre définition de période : c'est le critère « bornes calculées au même
  endroit ».
- `DashboardController` : `@GetMapping("/reader-statistics")`, mêmes paramètres que
  `getBookStatistics` (`@RequestParam(defaultValue = "month") StatisticsPeriod period`,
  `@RequestParam(required = false) Long libraryId`). Le `defaultValue` est nécessaire :
  un paramètre requis absent donne 500 dans ce projet (`GlobalExceptionHandler`).

### 4. Sécurité et collection Bruno

- `SecurityConfig`, bloc « Dashboard » : 
  `.requestMatchers(HttpMethod.GET, "/api/v1/dashboard/reader-statistics").hasAnyRole(LIBRARIAN, ADMIN)`.
  Sans cette ligne, la règle de repli `.anyRequest().authenticated()` laisse passer un
  élève connecté : 200 au lieu de 403, et les noms des élèves lui sont servis.
- `server/API/DashboardController/getReaderStatistics.bru` (`seq: 4`), sur le modèle de
  `getBookStatistics.bru` ; compléter le bloc `docs` de `folder.bru` : la ligne
  `GET /dashboard/reader-statistics librarian, admin` et un paragraphe (les 10 plus
  grands lecteurs élèves, les houses et key stages ayant au moins un élève actif, avec
  emprunts sur la bibliothèque et effectif sur toute l'école ; mêmes règles
  `period`, `libraryId`, 404, 403).

À ce stade, `./mvnw -q test` doit passer avec les tests de la carte.

### 5. Front : l'appel d'API et la seconde ligne partagée

- `web/src/api/dashboard.js` : `getReaderStatistics(libraryId, period)` sur
  `fetchDashboard('reader-statistics', { period, libraryId }, 'reader statistics')`.
- Déplacer `borrowerDetails` de `overdue-loans-bks.js` vers
  `web/src/features/dashboard/student-details.js`, exporté sous le nom
  `studentDetails({ keyStage, house })`, et l'importer dans `overdue-loans-bks.js`.
  Même code, même résultat (« KS-1 · Picasso », chaîne vide sans l'un ni l'autre).

### 6. Front : le composant `reader-statistics-bks`

`web/src/features/dashboard/reader-statistics-bks/reader-statistics-bks.js` et
`reader-statistics-bks-styles.js`, sur le modèle de `book-statistics-bks` (propriétés
`statistics` et `period`, `:host` en grille `repeat(auto-fit, minmax(18rem, 1fr))`,
cartes `section` grises, titres `h2` en petites capitales) :

- `<section aria-labelledby="top-readers-title">`, `h2` « Top readers » : si
  `topReaders` est vide, `<p>No loans ${periodPhrase(period)}.</p>` ; sinon un `<ol>`
  dont chaque `li` porte le rang, `.reader-name` (`firstName lastName`),
  `.reader-details` seulement si `studentDetails(reader)` n'est pas vide, la barre
  proportionnelle de `book-statistics-bks` et `.loan-count`.
- `<section aria-labelledby="houses-title">`, `h2` « Houses » : `<p>No houses yet.</p>`
  si `houses` est vide, sinon un `<table>` « House | Loans | Students | Per student ».
- `<section aria-labelledby="key-stages-title">`, `h2` « Key stages » : idem, « No key
  stages yet. », première colonne = libellé `KEY_STAGES` du `keyStage`.
- « Per student » : `(loans / students).toFixed(1)` (`students` n'est jamais 0, la
  requête exclut ces lignes).
- Styles du tableau : reprendre ceux de `overdue-loans-bks-styles.js`. Pas de
  `sharedStyles` dans ce composant, donc pas le piège de spécificité du `CLAUDE.md`.

Les identifiants `aria-labelledby` sont dans le shadow root du composant : pas de
collision avec `most-borrowed-title` de `book-statistics-bks`.

### 7. Front : brancher la section dans `home-view`

`web/src/views/home-view/home-view.js` :

- dans le bloc `if (isStaff())` du constructeur, une quatrième `Task`
  `_readerStatisticsTask` : `task: ([libraryId, period]) => getReaderStatistics(libraryId, period)`,
  `args: () => [this._libraryId, this._period]`. Hors de ce bloc, un élève recevrait un
  403 affiché comme « You do not have permission to do that » (NOTES).
- dans `_renderOverview`, après le rendu de `_bookStatisticsTask`, dans un
  `<div class="reader-statistics">` (marge haute de 1.5rem dans
  `home-view-styles.js`) : `pending` → `spinner-bks`, `complete` →
  `<reader-statistics-bks .statistics=… .period=${this._period}>`, `error` → une
  constante `READER_STATISTICS_LOAD_ERROR` « Could not load the reader statistics. Try
  again later. », sur le modèle de `STATISTICS_LOAD_ERROR`.

Lancer `npm run lint` dans `web/` : seuls les cinq fichiers déjà refusés par prettier
(NOTES) peuvent apparaître ; aucun fichier touché ici ne doit y figurer.

---

## Trace des critères d'acceptation

| Critère de la spec | Étape |
|---|---|
| Chaque scénario a un test `US-04: …` | carte des tests (écrits par l'agent de test) |
| Tests backend entiers + fichiers e2e de la carte | 1-4 (back), 5-7 (front) |
| `npm run lint` sans nouvelle erreur | 5-7 |
| Fichier `.bru` pour le nouvel endpoint | 4 |
| Accès `LIBRARIAN`/`ADMIN` dans `SecurityConfig`, couvert par `ApiAuthorizationMatrixTest` | 4 ; tests existants changés |
| Bornes de période d'US-03, au même endroit | 3 (`StatisticsPeriod.startOn`, rien d'autre) |
| Key stage affiché avec les libellés `KEY_STAGES` | 5, 6 |
| Commentaires en anglais, limités | 2 (deux commentaires prévus, sur l'absence de filtre `deletedAt`) |

Aucune étape ne sert un critère absent : l'extraction de `studentDetails` (étape 5)
sert l'affichage « KS-4 · Dali » du premier scénario.

---

## Où ça risque de casser

- **Étape 2, `count(DISTINCT CASE WHEN … END)` en JPQL.** Hibernate 6 l'accepte en
  principe ; s'il le refuse au démarrage (erreur de parsing de la requête, contexte qui
  ne démarre pas), passer les deux requêtes de classement en `nativeQuery = true` avec
  `count(DISTINCT u.id) FILTER (WHERE u.is_active)` et `u.role = 'user'`, et un
  constructeur de DTO par projection d'interface ou `Object[]`. Le `LEFT JOIN … ON` à
  conditions multiples avec `c.library.id` est déjà utilisé par
  `BookRepository.findLeastBorrowedBooks` et fonctionne.
- **Étape 2, tri des key stages.** Si les lignes sortent par ordre alphabétique
  (`ks_1 … ks_5, pre_school`), c'est que le tri se fait sur du texte : vérifier que
  `ORDER BY u.keyStage` porte sur la colonne enum et non sur un `CAST`.
- **Tests d'intégration sur les houses** : un test qui oublie
  `onlyTestStudentsAreActive()` voit les 9 élèves de la base de dev dans Dali, Goya,
  Picasso, Velazquez — effectifs faux de 2 ou 3, sans erreur. Un test qui oublie
  `today(…)` reçoit 500.
- **Test de matrice et scénario 403** : sans la ligne de l'étape 4, `USER` reçoit 200
  (repli `.anyRequest().authenticated()`), et la ligne de matrice comme le test 403
  échouent — c'est l'échec attendu tant que l'étape 4 n'est pas faite.
- **Étape 2, le filtre `deletedAt` par réflexe.** `findMostBorrowedBooks`, voisine de
  `findTopReaders`, filtre `bk.deletedAt IS NULL`, et le `CLAUDE.md` demande ce filtre
  sur toute lecture de `book` ou `copy`. L'ajouter ici fait échouer « les prêts d'un
  livre supprimé comptent toujours pour leur lecteur » (Clara à 1 au lieu de 3) : c'est
  le test qui dit que le filtre est de trop, pas l'inverse.
- **Bout en bout « houses classées par moyenne »** : si une house des fixtures apparaît
  avant les quatre houses du test, c'est qu'un emprunt d'une autre bibliothèque a été
  compté — le filtre `c` de l'étape 2 est faux.

---

## Problèmes trouvés dans la spec

Aucun. La question des emprunts d'un livre supprimé, ouverte dans la version précédente
de ce plan, est tranchée par la spec amendée le 2026-12-14 (Décisions, scénario « les
prêts d'un livre supprimé comptent toujours pour leur lecteur », Points de vigilance) :
ils comptent dans les trois classements, ce que l'étape 2 faisait déjà.

Écarts entre documents et code, à corriger dans les documents :

- `ApiAuthorizationMatrixTest`, Javadoc de `permissionMatrix()` : « The 50 business
  endpoints » pour 52 lignes (53 après cette story). Corrigé à l'étape des tests existants.
