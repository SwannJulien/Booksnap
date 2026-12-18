# US-02 — Le tableau de bord ne montre plus les livres les moins empruntés

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Tableau de bord cliquable |
| **Status** | approved 2026-12-18 |
| **Kind** | feature |
| **Depends on** | — |
| **Blocks** | — |
| **Scope** | back + front |
| **Breaks existing behavior?** | Oui — la carte "Least borrowed" disparaît de l'accueil, et `GET /api/v1/dashboard/book-statistics` ne renvoie plus `notBorrowed` ni `leastBorrowed` |

---

## Story

**As a** bibliothécaire ou administrateur
**I want** un tableau de bord sans la carte "Least borrowed", ses statistiques rangées deux par deux
**so that** je ne lise plus une information dont je ne me sers pas, et que les cartes qui restent se comparent d'un coup d'œil

## Context

L'accueil montre cinq cartes de statistiques, toutes soumises au choix de période. Le titre
au-dessus des boutons de période ne nomme que les livres :

```js
// web/src/views/home-view/home-view.js
<div class="period-filter">
  <h2>Most and least borrowed books</h2>
  <div class="period-options" role="group" aria-label="Period">
…
${this._bookStatisticsTask.render({ … <book-statistics-bks …> })}
<div class="reader-statistics">
  ${this._readerStatisticsTask.render({ … <reader-statistics-bks …> })}
</div>
```

`book-statistics-bks` rend deux régions, "Most borrowed" et "Least borrowed" (`aria-labelledby`),
dans sa propre grille (`repeat(auto-fit, minmax(min(18rem, 100%), 1fr))`) ;
`reader-statistics-bks` en rend trois, "Top readers", "Houses", "Key stages", dans une autre grille
(`minmax(min(24rem, 100%), 1fr)`). Sur un écran large on voit donc aujourd'hui une ligne
Most borrowed | Least borrowed, puis Top readers | Houses | Key stages selon la largeur.

L'API sert les deux listes de livres en une réponse :

```java
// server/src/main/java/net/booksnap/domain/dashboard/api/dto/BookStatisticsResponse.java
public record BookStatisticsResponse(List<MostBorrowedBook> mostBorrowed,
                                     long notBorrowed,
                                     List<LeastBorrowedBook> leastBorrowed) {
}
```

`notBorrowed` et `leastBorrowed` viennent de `BookRepository.countNotBorrowedBooks` et
`findLeastBorrowedBooks`, appelés seulement par `DashboardServiceImpl.getBookStatistics`. Le seul
client de l'endpoint est `web/src/api/dashboard.js` (l'accueil).

Les tests feat-11 qui portent sur "Least borrowed" : dans `web/test/e2e/dashboard.spec.js`,
"\"Least borrowed\" announces the number of books not borrowed and lists them first", "among books
not borrowed, those asleep the longest come first", "a single book not borrowed is announced in the
singular", la moitié "Least borrowed" de "a library with no books says so", et le titre lu par
"the default period is \"This month\"" ; dans `DashboardTest`, "a book with no owned copy in the
library is not among the least borrowed" et les assertions `leastBorrowed` de "a deleted book
appears in neither list" et "the library choice filters both lists".

L'accueil passe déjà en une colonne sous `56.25rem` (`counter-cards-bks`, `overdue-loans-bks`,
`home-view`).

---

## Decisions and non-goals

- **La carte disparaît, et l'API cesse de calculer ce qu'elle montrait** — choisi par l'utilisateur le 2026-12-18 : « Pas besoin de cette information au final. » `notBorrowed`, `leastBorrowed` et les deux requêtes qui les calculent sont retirés ; rejeté : garder l'API intacte et ne retirer que la carte, qui laisserait deux requêtes tourner pour rien à chaque changement de période. Le contrat ne change que pour l'accueil, son seul client.
- **Les tests feat-11 propres à "Least borrowed" sont supprimés, pas réécrits** — la règle qu'ils gardaient n'existe plus. Ceux qui mêlent les deux listes ne gardent que leur partie "Most borrowed".
- **Le titre au-dessus des boutons de période devient "Statistics"** — choisi par l'utilisateur le 2026-12-18 : la période gouverne les quatre cartes qui restent, pas seulement les livres. Rejetés : "Most borrowed books", "Borrowing statistics" (d'abord retenu, puis écarté par l'utilisateur).
- **Sur écran large, une grille de deux colonnes : Most borrowed | Top readers, puis Houses | Key stages** — demandé par l'utilisateur.
- **Assumed, not confirmed** : « écran large » commence là où l'accueil cesse d'être en une colonne, au-dessus de `56.25rem` (900 px) ; en dessous, les quatre cartes s'empilent dans l'ordre Most borrowed, Top readers, Houses, Key stages.

**Out of scope for this story** : rendre ces quatre cartes cliquables comme les compteurs de US-01.

---

## Scenarios

### Scenario: the dashboard shows no "Least borrowed" card

```gherkin
Given a signed-in librarian
When they open the home page
Then there is no "Least borrowed" region and no text "not borrowed"
And the heading beside the period buttons reads "Statistics"
And the "Most borrowed" region is still shown
```

### Scenario: the book statistics return only the most borrowed books

```gherkin
Given a library with one book borrowed this month and one never borrowed
When a librarian asks for GET /api/v1/dashboard/book-statistics?period=month&libraryId=<that library>
Then the answer is 200 and holds "mostBorrowed" listing the borrowed book
And it holds neither "notBorrowed" nor "leastBorrowed"
```

### Scenario: on a wide screen, "Most borrowed" sits beside "Top readers" and "Houses" beside "Key stages" below them

```gherkin
Given a signed-in librarian, in a 1280 × 900 window
When they open the home page
Then "Most borrowed" and "Top readers" are side by side, "Most borrowed" on the left
And "Houses" and "Key stages" are side by side below them, "Houses" on the left, "Houses" aligned with "Most borrowed"
```

### Scenario: on a phone, the four statistics cards stack in one column

```gherkin
Given a signed-in librarian, in a 390 × 844 window
When they open the home page
Then "Most borrowed", "Top readers", "Houses" and "Key stages" are one above the other, in that order, all at the same left edge
```

---

## Acceptance criteria

- [x] `BookStatisticsResponse` holds `mostBorrowed` only; `LeastBorrowedBook`, `BookRepository.findLeastBorrowedBooks` and `countNotBorrowedBooks` are deleted
- [x] `book-statistics-bks` no longer renders "Least borrowed", its "books not borrowed" line, "Never borrowed" / "Last borrowed …" nor "No books in this library."; its now unused code and styles go with it
- [x] The feat-11 tests about "Least borrowed" (listed in Context) are deleted; those mixing both lists keep their "Most borrowed" assertions; the regions keep their names and `aria-labelledby`, so the other feat-11 tests of `dashboard.spec.js` pass unchanged
- [x] Every scenario has an automated test named `feat-15: <scenario title>`
- [x] The whole test suite passes (`./mvnw -q test` from `server/`)
- [x] If the test map names end-to-end tests: their files pass (`npm run test:e2e -- <files>` in `web/`) — the whole end-to-end suite runs at `/pr`
- [x] If `web/` changed: `npm run lint` in `web/` reports no new error
- [x] A new endpoint has a `.bru` file in `server/API/<Controller>/`; a changed contract updates the existing one
- [x] A schema change is a new `V<n>__….sql`; no applied migration is edited
- [x] The backend starts with `ddl-auto=validate` passing
- [x] Comments in code are in English and kept to what the code cannot say (`.claude/CLAUDE.md`, "Comments are the exception")

---

## End-to-end verification

**Setup** : `server/scripts/reset-dev-db.sh --yes`, backend `:8080`, `npm run dev` dans `web/`,
connexion `librarian@example.com` / `booksnap-librarian`, fenêtre de bureau large.

1. Accueil → plus de carte "Least borrowed" ; le titre au-dessus des périodes se lit "Statistics".
2. Regarder les statistiques → Most borrowed à gauche de Top readers ; dessous, Houses à gauche de Key stages ; les deux colonnes alignées.
3. Choisir "School year", puis "Preschool" → les quatre cartes se mettent à jour, la grille ne bouge pas.
4. Rétrécir la fenêtre à la largeur d'un téléphone (ou outils de développement, 390 px) → une colonne : Most borrowed, Top readers, Houses, Key stages.

**Cleanup** : aucun — rien n'est écrit.

---

## Watch out for

- **Ne fais pas de la grille un `<a>` ou un `div` qui remplace les `section`** — les tests feat-11 trouvent chaque carte par `getByRole('region', { name })` ; le titre et son `aria-labelledby` restent.
- **Ne mets pas Top readers à côté de Most borrowed en ajoutant une colonne à la grille de `book-statistics-bks`** — les cartes viennent de deux composants et de deux requêtes ; la grille de deux colonnes doit les réunir, sinon la deuxième ligne reprend la grille à trois colonnes de `reader-statistics-bks`.
- **Ne réécris pas les tests "Least borrowed" pour qu'ils vérifient l'absence de la carte** — un seul scénario le fait ; les autres disparaissent avec leur règle.
- **`booksnap_e2e` est partagé** — un test de mise en page ne dépend pas du nombre de lignes des cartes : il compare des positions (gauche, haut), pas des hauteurs.
