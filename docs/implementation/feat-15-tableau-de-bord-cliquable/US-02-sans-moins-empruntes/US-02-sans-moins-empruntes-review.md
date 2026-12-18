# US-02 — Review

[← Spec](US-02-sans-moins-empruntes-spec.md) · [← Plan](US-02-sans-moins-empruntes-plan.md) · [← Feature](../README.md)

| | |
|---|---|
| **Round** | 1 — 2026-12-18 |
| **Diff reviewed** | arbre de travail (non commité, plus les fichiers non suivis) contre `ade95d0` |
| **Fingerprint** | `df65d91f3cf5c5dc8d110bb6e2fcf50b8f3d71fe` |
| **Files outside the story** | aucun — `README.md` de la feature (ligne US-02 ajoutée) et `NOTES.md` relèvent des étapes spec/plan de cette story |
| **Verdict** | ready for walkthrough |

> Review writes the findings; build fills **Status** when it answers them, and
> the next round checks them. Nothing else in this document is edited by build.

---

## Criteria unticked

Aucun. Preuves, critère par critère :

- **`BookStatisticsResponse` ne garde que `mostBorrowed` ; `LeastBorrowedBook`, `findLeastBorrowedBooks`, `countNotBorrowedBooks` supprimés** — diff ; `grep -rni "leastBorrowed|notBorrowed|LeastBorrowedBook|countNotBorrowed"` hors `docs/implementation/feat-15` ne trouve plus que les deux assertions d'absence de `DashboardTest` et le test e2e d'absence.
- **`book-statistics-bks` ne rend plus "Least borrowed" et ses textes ; code et styles inutiles partis** — `book-statistics-bks.js` ne rend que la section `tone-most` ; `formatDate`, `TREND_DOWN_ICON`, `lastBorrowedLabel`, `detail`, `.not-borrowed`, `.last-borrowed`, `.tone-least` supprimés ; lint sans erreur.
- **Tests feat-11 "Least borrowed" supprimés, mixtes réduits à "Most borrowed", régions intactes** — diff de `dashboard.spec.js` et `DashboardTest.java` conforme au tableau « Existing tests this story changes » du plan ; les 47 tests de `dashboard.spec.js` passent.
- **Chaque scénario a un test `feat-15: …`** — les quatre titres trouvés tels quels : `DashboardTest.java:247`, `dashboard.spec.js:1047`, `:1076`, `:1100`.
- **`./mvnw -q test` passe** — 449/449 (voir ci-dessous).
- **Fichiers e2e de la test map** — `dashboard.spec.js` 47/47.
- **`npm run lint`** — 0 erreur, 9 avertissements `no-console` préexistants.
- **`.bru`** — `folder.bru` ne décrit plus que « the 10 most borrowed books ».
- **Migration** — aucun changement de schéma, aucune migration touchée.
- **`ddl-auto=validate`** — la suite `@SpringBootTest` démarre le contexte ; aucune entité touchée.
- **Commentaires** — le diff n'ajoute aucun commentaire ; il en supprime un devenu sans objet.

## Lint and tests

| Level | Command | Result |
|---|---|---|
| lint | `npm run lint` (dans `web/`) | pass — 0 erreur, 9 avertissements `no-console` préexistants ; Prettier OK |
| back unit + integration | `./mvnw -q test` (depuis `server/`) | 449 / 449 (`DashboardTest` 35 / 35) |
| end-to-end | `npm run test:e2e -- test/e2e/dashboard.spec.js` (dans `web/`) | 47 / 47 |

Contrôle supplémentaire, hors suite : script Playwright jetable contre `:5000`/`:8080` (base de dev, démo), positions et débordement des quatre sections à 390, 920, 1000 et 1280 px. Deux colonnes alignées au-dessus de 900 px, une colonne à 390 px ; `scrollWidth == clientWidth` pour chaque section, y compris Houses à 920 px — le débordement redouté par le plan (pas 4) ne se produit pas.

## Mutation testing

`./mvnw -q test-compile org.pitest:pitest-maven:mutationCoverage -DtargetClasses=net.booksnap.domain.dashboard.service.DashboardServiceImpl -DtargetTests='net.booksnap.domain.dashboard.*'` — 11 mutants, 7 tués.

Seules les lignes 86–87 (`getBookStatistics`, le `return`) sont modifiées par la story : le seul mutant qui y porte (« replaced return value with null », l. 86) est tué. Aucun survivant sur les lignes de la story.

Les deux survivants (l. 83 et 92, « removed call to requireKnownLibrary » dans `getBookStatistics` et `getReaderStatistics`) sont sur des lignes que la story ne touche pas : feat-11, hors périmètre (voir N2).

| Where | Change the tool made | Became |
|---|---|---|
| — | aucun survivant sur les lignes de la story | — |

---

## Findings

### Blocking

Aucun.

### Should fix

Aucun.

### Notes

- **N1** — Pendant un changement de période ou de bibliothèque, chaque `Task` repasse en `pending` et son composant est remplacé par un `spinner-bks`, qui devient une cellule de la grille `.statistics` : les cartes se réarrangent brièvement jusqu'à la fin des deux requêtes. Le plan (pas 4) l'accepte ; l'étape 3 de l'End-to-end verification dit « la grille ne bouge pas » — à juger au walkthrough, à l'état stable.
- **N2** — Hors story : PIT montre qu'aucun test du package `dashboard` ne remarque la suppression de `requireKnownLibrary(libraryId)` dans `getBookStatistics` (l. 83) et `getReaderStatistics` (l. 92) — le 404 d'une bibliothèque inconnue sur ces deux endpoints n'est vérifié par aucun test de ce package (feat-11).
- **N3** — Le test du scénario « on a wide screen… » vérifie « Houses … below them » par `housesBox.y > mostBorrowedBox.y` (haut sous haut), pas sous le bas de la première ligne. Dans une grille c'est équivalent ; signalé seulement parce que l'assertion est plus faible que la phrase.
- **N4** — `npx prettier --check src` signale `web/src/styles.css`, fichier que la story ne touche pas ; `npm run lint` ne le vérifie pas et passe.

### Spec problems

Aucun.

---

## Previous round

Premier tour.
