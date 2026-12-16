# US-04 — Review

[← Spec](US-04-couverture-fichier-demo-spec.md) · [← Plan](US-04-couverture-fichier-demo-plan.md) · [← Feature](../README.md)

| | |
|---|---|
| **Round** | 1 — 2026-12-16 |
| **Diff reviewed** | arbre de travail contre `cb520f6` (modifié, fichiers non suivis compris) |
| **Fingerprint** | `ca48c9449d97ea32b4577c7667242750ce2cfb31` |
| **Files outside the story** | `docs/implementation/feat-12-mode-demo/US-05-longueur-champs-livre/US-05-longueur-champs-livre-spec.md` (statut `draft` → `approved 16/12/2026`) : approbation de la spec d'US-05, pas du travail d'US-04 — non revue |
| **Verdict** | ready for walkthrough |

> Review writes the findings; build fills **Status** when it answers them, and
> the next round checks them. Nothing else in this document is edited by build.

---

## Criteria unticked

Aucun. Chaque critère coché vérifié :

- **Lecture du mode par US-02, aucun nouvel endpoint** — `cover-upload-bks.js` importe `getDemoMode` de `api/demo.js` ; aucun mapping ajouté côté serveur (diff de `server/src/main`).
- **Champ fichier non rendu en démo** — `render()` ne produit `<input type="file">` que si `_demoMode === false` ; les tests de bout en bout démo affirment `input[type=file]` absent (`toHaveCount(0)`) dans les deux formulaires, et passent.
- **Refus 423 avant toute écriture, `ApiError`** — première instruction de `CoverController.uploadCoverImage` ; `CoverApiDemoModeTest.refusesACoverSentFromAFile` : 423, `status`/`message`, ligne `cover` identique (image, type, `last_modified_date`) ; passe.
- **Handler 405 sans trace** — `GlobalExceptionHandler.handleMethodNotSupported`, message fixe, en-tête `Allow` ; les deux tests `DELETE` affirment 405, `path`, pas de `trace`, pas de « Exception » dans le corps ; passent.
- **Route, règle `SecurityConfig`, `deleteCover.bru` supprimées ; `deleteCoverImage` reste** — `grep` : plus aucun `DeleteMapping` ni règle `DELETE /api/v1/covers/*` ; `deleteCover.bru` supprimé (indexé) ; `CoverServiceImpl.deleteCoverImage` toujours appelé par `moveCoverImage` (ligne 91).
- **`.bru`** — `uploadCover.bru` documente le 423 ; `folder.bru` ne liste plus `DELETE` et signale le 423.
- **Bout en bout démo sur `:5181`, Open Library simulé côté serveur** — `covers.spec.js`, `describe` démo avec `test.use({ baseURL: …DEMO_FRONTEND_PORT })` ; faux Open Library programmé par `support/open-library.js` ; le seul `page.route` vise `/api/v1/demo-mode` (notre API), pas Open Library.
- **Critères permanents** — 9 tests `feat-12:` pour 9 scénarios (le scénario 405 en deux tests, un par mode) ; suite backend, lint et fichiers de bout en bout verts (ci-dessous) ; `.bru` à jour ; pas de migration ; commentaires en anglais et limités aux contraintes (refus dans le contrôleur et pas dans le service, lecture non mise en cache).

## Lint and tests

| Level | Command | Result |
|---|---|---|
| lint | `npm run lint` dans `web/` | 0 erreur, 9 avertissements `no-console` préexistants ; format OK |
| back unit + integration | `./mvnw -q test` depuis `server/` | 411 / 411 (dont `CoverApiTest` 2/2, `CoverApiDemoModeTest` 2/2, `ApiAuthorizationMatrixTest` vert) |
| end-to-end | `npm run test:e2e -- test/e2e/covers.spec.js test/e2e/isbn-lookup.spec.js test/e2e/edit-book.spec.js` dans `web/` (lancé après la suite backend) | 17 / 17 |

---

## Findings

### Blocking

Aucun.

Lecture des tests contre les scénarios :

- Formulaire d'ajout en démo : aucun `filechooser` (écoute + `waitForEvent` qui doit expirer), texte du refus dans `cover-upload-bks`, `p.no-cover` « No cover available ». Complet.
- Formulaire de modification en démo : livre créé avec une couverture Open Library par l'API, aucun sélecteur, refus, `img.cover-preview` toujours visible. Complet.
- Refus serveur : voir critères. Complet.
- ISBN lookup en démo : aperçu et « Change Cover » dans le formulaire, pas d'avertissement de couverture, couverture enregistrée = `openLibraryCover('a')`, image « Book cover » dans la ligne (rendue seulement quand la couverture a été chargée, `book-table-bks._renderCover`). Complet.
- Mode inconnu : réponse de `/api/v1/demo-mode` retenue après la connexion, aucun sélecteur. Le test échouerait si le champ était rendu ou cliqué tant que `_demoMode` est `null`. Complet.
- Hors démo, deux formulaires : `filechooser` à chaque clic, texte du refus jamais présent. Complet.
- Acceptation serveur hors démo : 201, octets stockés = octets envoyés. Complet.
- `DELETE` dans les deux modes : 405, couverture toujours là. Complet.
- Changement d'ISBN en démo : couverture enregistrée sous le nouvel ISBN, image dans la ligne. Complet.

### Should fix

Aucun.

### Notes

- **N1** — `cover-upload-bks.reset()` (`web/src/features/cover/cover-upload-bks/cover-upload-bks.js:221`) ne remet pas `_refusalShown` à `false`. En démo, après un ajout réussi depuis `add-book-view` (qui appelle `bookForm.reset()`), le message « Covers cannot be changed in demo mode. » reste affiché sous le bouton du formulaire vidé. Le message reste vrai et aucun scénario n'en parle ; laissé tel quel, à trancher par l'utilisateur.
- **N2** — Le tableau « Les routes des couvertures » de la spec dit que `DELETE /api/v1/covers/{isbn}` n'était appelé par « ni les tests » : `ApiAuthorizationMatrixTest` l'appelait (relevé par le plan). Build a retiré la ligne de la matrice et passé la Javadoc à 54 endpoints, ce que le plan prévoyait ; 54 lignes `Arguments.of(HttpMethod…` comptées.
- **N3** — Le changement vaut aussi pour la modale « Add New Book » de `catalog-view` (troisième utilisateur de `book-form-bks`, relevé par le plan et NOTES.md) ; aucun test ne la vise, la spec ne la nomme pas.
- **N4** — Les aides `bookForm`, `lookUp`, `fillCopyDetails`, `submitBook`, `openUpdateForm`, `saveUpdate` ont été déplacées de `isbn-lookup.spec.js` et `edit-book.spec.js` vers `web/test/e2e/support/book-forms.js`, comme le plan le suggérait en cas de réutilisation ; les deux fichiers passent.
- **N5** — `src/styles.css` n'est pas au format Prettier (`npx prettier --check src test`), mais `npm run lint` ne le vérifie pas et le fichier n'est pas touché par la story.

### Spec problems

Aucun.

---

## Previous round

Premier tour.
