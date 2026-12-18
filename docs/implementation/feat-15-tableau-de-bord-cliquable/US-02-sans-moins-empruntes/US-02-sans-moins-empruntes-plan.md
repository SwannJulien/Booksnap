# US-02 — Implementation plan

[← Spec](US-02-sans-moins-empruntes-spec.md) · [← Feature](../README.md)

> Disposable. The spec is the durable document; this plan is a route through the
> code as it stood on 2026-12-18 and may be deleted once the story ships.

## State of play

Rien de la story n'existe. Ce qui est en place :

- **API** — `DashboardController.getBookStatistics` → `DashboardServiceImpl.getBookStatistics`, qui
  construit `BookStatisticsResponse(mostBorrowed, notBorrowed, leastBorrowed)` à partir de
  `BorrowingRepository.findMostBorrowedBooks` (reste), `BookRepository.countNotBorrowedBooks` et
  `BookRepository.findLeastBorrowedBooks` (partent). `BookRepository` n'est injecté dans
  `DashboardServiceImpl` que pour ces deux appels ; aucun test ne construit `DashboardServiceImpl`
  à la main. Dans `BookRepository`, les imports `Status`, `LeastBorrowedBook`, `Limit`, `LocalDate`
  et `Collection` ne servent qu'à ces deux méthodes. `LeastBorrowedBook` n'a pas d'autre usage.
  `DemoDatasetTest` (l. 312) ne lit que `mostBorrowed` ; `ApiAuthorizationMatrixTest` et
  `SecurityConfig` ne visent que l'URL : inchangés.
- **Bruno** — `server/API/DashboardController/folder.bru` décrit, dans `docs`, « how many of the
  library's books were not borrowed, and the 10 least borrowed books… » ; `getBookStatistics.bru`
  ne décrit pas la réponse.
- **Front** — `web/src/api/dashboard.js` ne nomme aucun champ de la réponse : inchangé.
  `book-statistics-bks` rend `_mostBorrowedTpl` et `_leastBorrowedTpl` ; seul le second utilise
  `lastBorrowedLabel`, `formatDate`, `TREND_DOWN_ICON`, le paramètre `detail` de `_rowTpl` et les
  classes `.not-borrowed`, `.last-borrowed`, `.tone-least`. `TREND_DOWN_ICON`
  (`features/dashboard/section-icons.js`) et `.tone-least` (`features/dashboard/section-title-styles.js`)
  n'ont pas d'autre utilisateur.
- **Mise en page** — chaque composant pose sa propre grille sur `:host`
  (`book-statistics-bks-styles.js` : `minmax(min(18rem, 100%), 1fr)` ;
  `reader-statistics-bks-styles.js` : `minmax(min(24rem, 100%), 1fr)`). `home-view` rend le premier
  directement, le second dans `<div class="reader-statistics">` (`margin-top: 1.5rem`). Les deux
  viennent de deux `Task` indépendantes (`_bookStatisticsTask`, `_readerStatisticsTask`).
  Le point de rupture mobile du projet est `@media (max-width: 56.25rem)`.
- **Titre** — `<h2>Most and least borrowed books</h2>` dans `.period-filter` de `home-view.js`.

---

## Design choices

- **Les deux composants s'effacent de la mise en page (`:host { display: contents }`) et c'est
  `home-view` qui pose la grille de deux colonnes sur un conteneur qui les reçoit tous deux** —
  leurs quatre `section` deviennent les cellules d'une même grille, placées dans l'ordre du DOM :
  Most borrowed, Top readers, Houses, Key stages. Rejeté : fusionner les deux composants (ou
  rendre les sections depuis `home-view`), qui casserait la séparation par requête que la spec
  demande de garder ; et ajouter une colonne à l'une des deux grilles, que la spec écarte
  (« Watch out for »). Écart au motif du projet : aujourd'hui chaque composant du tableau de bord
  dispose lui-même ses sections ; avec ce choix, ils ne savent plus se disposer seuls hors d'une
  grille parente (ils ne servent qu'à l'accueil). `display: contents` existe déjà dans le projet
  (`borrowing-view-styles.js`, `catalog-view-styles.js`), mais jamais sur un `:host`. Coût du
  retour arrière : deux règles CSS et un conteneur. Stories suivantes : aucune dans cette feature ;
  rendre ces cartes cliquables (hors périmètre ici) devra garder les `section` comme enfants
  directs de la racine d'ombre, sans enveloppe intermédiaire, sinon la grille ne voit plus les
  cartes.

---

## Test map

| Scenario | Level | Test file | Drives | Setup |
|---|---|---|---|---|
| the dashboard shows no "Least borrowed" card | end-to-end | `web/test/e2e/dashboard.spec.js` | `/` signé comme bibliothécaire ; `getByRole('region', { name: 'Least borrowed', exact: true })` → 0 ; `page.getByText('not borrowed')` → 0 ; `getByRole('heading', { name: 'Statistics', exact: true })` visible, sur la même ligne que `getByRole('group', { name: 'Period' })` comme dans le test « the default period is "This month" » ; `getByRole('region', { name: 'Most borrowed', exact: true })` visible | helper existant `openDashboardAsBob(page)` (`signIn(page, ACCOUNTS.librarian)` puis `page.goto('/')`). Attendre que la région "Most borrowed" soit visible avant d'affirmer les absences, sinon elles passent pendant le chargement |
| the book statistics return only the most borrowed books | back integration | `server/src/test/java/net/booksnap/domain/dashboard/api/DashboardTest.java` | `GET /api/v1/dashboard/book-statistics?period=month&libraryId=<id>` en `LIBRARIAN` (helper `bookStatistics("month", library)`) ; la réponse 200 a `mostBorrowed` contenant le livre emprunté, et `has("notBorrowed")` / `has("leastBorrowed")` faux | helpers existants de la classe : `today("2026-12-13")` (le `Clock` est mocké), `createLibrary()`, `createBook(...)` ×2, `copyOf(book, library)` pour chacun, `borrow(copy, "returned", "2026-12-02", "2026-12-09")` pour un seul. `@Transactional`, tout est annulé |
| on a wide screen, "Most borrowed" sits beside "Top readers" and "Houses" beside "Key stages" below them | end-to-end | `web/test/e2e/dashboard.spec.js` | `page.setViewportSize({ width: 1280, height: 900 })` avant `openDashboardAsBob` (comme `demo-sign-in.spec.js`), ou `test.use({ viewport })` dans un `describe` (comme `catalog-polish.spec.js`) ; `boundingBox()` des régions "Most borrowed", "Top readers", "Houses", "Key stages" (`getByRole('region', { name, exact: true })`) ; comparer `x` et `y` : même `y` pour Most borrowed et Top readers, Most borrowed à gauche ; même `y` pour Houses et Key stages, sous la première ligne ; même `x` pour Houses et Most borrowed (et pour Key stages et Top readers) | `openDashboardAsBob(page)` sur "All libraries", aucune donnée créée. Attendre les quatre régions visibles avant de lire les boîtes. Comparer des positions, jamais des hauteurs ni un nombre de lignes : `booksnap_e2e` est partagé. Tolérance d'un pixel sur les égalités |
| on a phone, the four statistics cards stack in one column | end-to-end | `web/test/e2e/dashboard.spec.js` | viewport `{ width: 390, height: 844 }` ; mêmes quatre régions ; `x` égaux (tolérance d'un pixel), `y` strictement croissants dans l'ordre Most borrowed, Top readers, Houses, Key stages | comme la ligne précédente |

Noms : `feat-15: <scenario title>` tel quel (les titres sont déjà en anglais).

### Existing tests this story changes

| Test | Asserts today | Superseded by |
|---|---|---|
| `DashboardTest` — "feat-11: a book with no owned copy in the library is not among the least borrowed" | `leastBorrowed` exclut un livre sans copie possédée ; `notBorrowed` vaut 1 | supprimé (décision de la spec) ; l'absence des champs est prouvée par "the book statistics return only the most borrowed books" |
| `DashboardTest` — "feat-11: a deleted book appears in neither list" | le livre supprimé n'est ni dans `mostBorrowed` ni dans `leastBorrowed` | garder l'assertion `mostBorrowed`, retirer `leastBorrowed`. Le nom parle de deux listes : le renommer `feat-11: a deleted book is not among the most borrowed` (préfixe feat-11 gardé, la règle vient de feat-11) |
| `DashboardTest` — "feat-11: the library choice filters both lists" | `mostBorrowed` et `leastBorrowed` filtrés par bibliothèque | garder les assertions `mostBorrowed`, retirer la ligne `leastBorrowed` ; renommer `feat-11: the library choice filters the most borrowed books` |
| `dashboard.spec.js` — "feat-11: the default period is \"This month\"" | le titre "Most and least borrowed books" est sur la ligne des boutons de période et hors des régions "Most borrowed" et "Least borrowed" | même test, titre "Statistics" (`exact: true`), sans l'assertion sur la région "Least borrowed" ; voir aussi "the dashboard shows no \"Least borrowed\" card" |
| `dashboard.spec.js` — "feat-11: \"Least borrowed\" announces the number of books not borrowed and lists them first" | ligne "8 books not borrowed this month", 10 livres | supprimé |
| `dashboard.spec.js` — "feat-11: among books not borrowed, those asleep the longest come first" | ordre et libellés "Never borrowed" / "Last borrowed …" | supprimé |
| `dashboard.spec.js` — "feat-11: a single book not borrowed is announced in the singular" | "1 book not borrowed this month" | supprimé |
| `dashboard.spec.js` — "feat-11: a library with no books says so" | "No loans this month." dans Most borrowed et "No books in this library." dans Least borrowed | garder seulement l'assertion "Most borrowed" |

Après ces suppressions, `leastBorrowed`, `FIXTURE_TITLES` et `copiesOfEveryFixtureBook` ne servent
plus dans `dashboard.spec.js` : les supprimer aussi, sinon `npm run lint` échoue
(`no-unused-vars` est une erreur dans la config `@open-wc`). `rankedBooks`, `bookIdByTitle`,
`bookTitle` et `borrowToday` restent utilisés. Dans `DashboardTest`, la surcharge
`copyOf(long, long, String)` reste utilisée par `copyOf(long, long)`.

### Not automated

Aucun. Remarque pour le test-writer : le scénario « on a phone… » passe déjà avant la story
(les deux grilles actuelles s'empilent en une colonne à 390 px, et Least borrowed ne fait pas
partie des quatre régions comparées) — il ne peut pas échouer d'abord ; c'est un garde-fou de
non-régression. Les trois autres échouent avant la story.

---

## Steps

### 1. L'API ne calcule plus que les plus empruntés

Un seul pas, pour que le backend compile de bout en bout :

- `server/src/main/java/net/booksnap/domain/dashboard/api/dto/BookStatisticsResponse.java` :
  `public record BookStatisticsResponse(List<MostBorrowedBook> mostBorrowed) {}`.
- Supprimer `server/src/main/java/net/booksnap/domain/dashboard/api/dto/LeastBorrowedBook.java`.
- `server/src/main/java/net/booksnap/domain/book/repository/BookRepository.java` : supprimer
  `findLeastBorrowedBooks`, `countNotBorrowedBooks` et le commentaire `// Owned copies decide…`
  au-dessus, puis les imports devenus inutiles (`Status`, `LeastBorrowedBook`, `Limit`,
  `LocalDate`, `Collection`). La Javadoc de l'interface reste vraie.
- `server/src/main/java/net/booksnap/domain/dashboard/service/DashboardServiceImpl.java` :
  `getBookStatistics` renvoie `new BookStatisticsResponse(borrowingRepository.findMostBorrowedBooks(from, today, libraryId, Limit.of(BOOKS_SHOWN)))` ;
  retirer le champ, le paramètre de constructeur et l'import `BookRepository`. `Status`
  (copie) reste utilisé par `getCounters`.

À ce stade, trois tests de `DashboardTest` échouent sur `leastBorrowed` / `notBorrowed` absents
(NPE sur `statistics.get(...)`) : c'est attendu, le test-writer les a déjà réécrits.

### 2. Le contrat documenté dans Bruno

`server/API/DashboardController/folder.bru`, bloc `docs`, paragraphe « The book statistics… » :
ne garder que « the 10 most borrowed books » (avec la période et les règles `libraryId`, 404 et
403 inchangées). `getBookStatistics.bru` ne bouge pas : ni l'URL ni les paramètres ne changent.

### 3. `book-statistics-bks` ne rend plus que "Most borrowed"

`web/src/features/dashboard/book-statistics-bks/book-statistics-bks.js` : `render()` ne rend que
`_mostBorrowedTpl(phrase)` ; supprimer `_leastBorrowedTpl`, `lastBorrowedLabel`, l'import de
`formatDate`, l'import de `TREND_DOWN_ICON`, et le paramètre `detail` de `_rowTpl` avec son
`span.last-borrowed`. La `section class="tone-most" aria-labelledby="most-borrowed-title"` et son
`h2` restent tels quels (les tests feat-11 trouvent la région par son nom).

`book-statistics-bks-styles.js` : supprimer `.not-borrowed` et `.last-borrowed`.

`web/src/features/dashboard/section-icons.js` : supprimer `TREND_DOWN_ICON`.
`web/src/features/dashboard/section-title-styles.js` : supprimer `.tone-least`.

### 4. Une seule grille de quatre cartes, posée par l'accueil

- `book-statistics-bks-styles.js` et `reader-statistics-bks-styles.js` : `:host` passe de
  `display: grid; grid-template-columns: …; gap: …` à `display: contents`.
- `web/src/views/home-view/home-view.js` : remplacer le `<div class="reader-statistics">` par un
  `<div class="statistics">` qui contient **les deux** `Task.render` (book puis reader), comme
  enfants directs — sinon les sections du premier ne sont pas des cellules de la grille.
- `home-view-styles.js` : retirer `.reader-statistics` du sélecteur `margin-top` (garder
  `.overdue-loans`) ; ajouter

  ```css
  .statistics {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 1.5rem;
  }
  ```

  et, dans le `@media (max-width: 56.25rem)` existant, `.statistics { grid-template-columns: minmax(0, 1fr); }`.

Pendant le chargement, le `spinner-bks` ou le message d'erreur d'une des deux tâches occupe une
cellule de la grille : acceptable, la grille se remet en place quand la tâche aboutit.

Dans les sections, `min-width: auto` d'un élément de grille vaut la largeur de son contenu : le
tableau Houses (`white-space: nowrap`, quatre colonnes) peut déborder sa colonne juste au-dessus
de 900 px. Si c'est le cas au walkthrough, ajouter `min-width: 0` et `overflow-x: auto` sur la
`section` de `reader-statistics-bks-styles.js` plutôt que de toucher au point de rupture, que la
spec fixe à `56.25rem`.

### 5. Le titre devient "Statistics"

`home-view.js`, `.period-filter` : `<h2>Statistics</h2>`. `STATISTICS_LOAD_ERROR` (« Could not
load the book statistics. ») reste juste : il ne concerne que la carte des livres.

### 6. Lint et format

`npm run format` puis `npm run lint` dans `web/` ; `./mvnw -q test` depuis `server/` ; puis
`npm run test:e2e -- test/e2e/dashboard.spec.js` dans `web/` (jamais en même temps que les tests
backend : les deux compilent dans `server/target`).

---

## Acceptance criteria trace

| Spec criterion | Step |
|---|---|
| `BookStatisticsResponse` ne garde que `mostBorrowed` ; `LeastBorrowedBook`, `findLeastBorrowedBooks`, `countNotBorrowedBooks` supprimés | 1 |
| `book-statistics-bks` ne rend plus "Least borrowed" et ses textes ; code et styles inutiles retirés | 3 |
| Tests feat-11 "Least borrowed" supprimés ; les mixtes gardent "Most borrowed" ; régions et `aria-labelledby` intacts | test-writer (tableau « Existing tests this story changes ») ; 3 garde les régions |
| Chaque scénario a un test `feat-15: …` | test-writer (Test map) |
| `./mvnw -q test` passe | 1, 6 |
| Les fichiers e2e de la test map passent | 3, 4, 5, 6 |
| `npm run lint` sans nouvelle erreur | 3, 6 (et suppression des helpers devenus inutiles côté test) |
| `.bru` mis à jour pour un contrat changé | 2 |
| Pas de migration | — (aucun changement de schéma : les requêtes supprimées ne lisaient que des tables existantes) |
| Le backend démarre avec `ddl-auto=validate` | 1 (aucune entité touchée) ; vérifié par la suite `@SpringBootTest` |
| Commentaires en anglais et rares | 1 (suppression d'un commentaire), aucun ajout prévu |

Aucun pas sans critère ; aucun critère sans pas.

---

## Where this is likely to break

- **Pas 4, grille vide d'un côté** : si un `Task.render` reste enveloppé (l'ancien
  `div.reader-statistics`, ou un nouveau `div` autour de l'un des deux), ses sections forment une
  seule cellule et le test « wide screen » voit Top readers sous Most borrowed. Les deux rendus
  doivent être enfants directs de `.statistics`.
- **Pas 4, `display: contents` oublié sur un `:host`** : le composant entier devient une cellule ;
  symptôme identique (Houses à côté de Top readers ou Key stages seul sur sa ligne).
- **Pas 3, lint** : un import resté (`formatDate`, `TREND_DOWN_ICON`) ou les helpers e2e devenus
  inutiles (`leastBorrowed`, `FIXTURE_TITLES`, `copiesOfEveryFixtureBook`) font échouer
  `npm run lint` sur `no-unused-vars`.
- **Pas 1** : `DashboardTest` échoue tant que ses trois tests mixtes ne sont pas réécrits — sur un
  `NullPointerException` de `statistics.get("leastBorrowed")`, pas sur une assertion.
- **Tests de mise en page** : une lecture de `boundingBox()` avant la fin des deux requêtes donne
  `null` ou une position de chargement ; attendre les quatre régions visibles.

---

## Problems found in the spec

Aucun. Deux précisions sans conséquence :

- Le scénario « on a phone… » est déjà vrai avant la story (voir « Not automated ») : son test ne
  peut pas échouer d'abord.
- Le critère « those mixing both lists keep their "Most borrowed" assertions » laisse deux noms de
  tests (« …in neither list », « …filters both lists ») qui ne disent plus vrai ; le plan propose
  de les renommer en gardant le préfixe feat-11.
