# US-06 — Revue

[← Spec](US-06-open-library-par-le-serveur-spec.md) · [← Plan](US-06-open-library-par-le-serveur-plan.md) · [← Feature](../README.md)

| | |
|---|---|
| **Tour** | 2 — 16/12/2026 |
| **Diff revu** | arbre de travail (modifié, fichiers non suivis compris) contre `0198c60` ; depuis le tour 1 : `web/test/e2e/isbn-lookup.spec.js` (B1), `server/src/main/java/net/booksnap/domain/openlibrary/service/IsbnLookupService.java`, `NOTES.md` |
| **Fingerprint** | `a6d83f700880301710121d8790949cd7b946a591` |
| **Fichiers hors de la story** | `docs/implementation/feat-12-mode-demo/US-04-couverture-fichier-demo/US-04-couverture-fichier-demo-spec.md`, `docs/implementation/feat-12-mode-demo/README.md` : travail de spec (US-04 réécrite pour dépendre d'US-06, US-06 insérée dans le tableau), pas du build ; non revus. `docs/GLOSSARY.md` (« Cover », « ISBN lookup ») : vocabulaire posé par la spec, rien à redire. |
| **Verdict** | prête pour la vérification de bout en bout |

> La revue écrit les constats ; le build remplit **Statut** quand il y répond, et
> le tour suivant les vérifie. Rien d'autre dans ce document n'est modifié par le build.

---

## Critères décochés

Aucun. Chaque critère coché tient :

- **Aucune URL d'Open Library dans le front** — `grep -rniE "openlibrary\.org|covers\.openlibrary" web/src` : rien ; `web/src/api/openLibrary.js` supprimé.
- **Adresse configurable, aucun test sur le vrai Open Library** — `booksnap.open-library.url` (`application.properties`) ; `server/src/test/resources/config/application.properties` la pointe sur `127.0.0.1:9` ; `IsbnLookupTest` et `OpenLibraryCoverImportTest` branchent `OpenLibraryStub` par `@DynamicPropertySource`.
- **Test de `catalog-polish.spec.js` simulé côté serveur** — `page.route` supprimé, `resetOpenLibrary()` ; passe.
- **Les deux instances du harnais utilisent la simulation** — `web/playwright.config.js` : `--booksnap.open-library.url=http://127.0.0.1:8190` dans `BOOKSNAP_E2E_BACKEND_ARGS` des deux backends, faux Open Library en premier `webServer`.
- **Délai d'attente** — `IsbnLookupTest.slowOpenLibraryTimesOut` (stub retardé de 5 s, délai 500 ms → 502 en moins de 3 s) passe.
- **Endpoints réservés au personnel, `.bru`** — `SecurityConfig` : `GET /api/v1/isbn-lookup/*`, `POST /api/v1/covers/open-library` en `LIBRARIAN`/`ADMIN` ; `ApiAuthorizationMatrixTest` à 55 endpoints passe ; `server/API/IsbnLookupController/`, `server/API/CoverController/importOpenLibraryCover.bru`.
- **`POST /api/v1/covers` ne reçoit plus que des fichiers** — `uploadCover` refuse tout ce qui n'est pas un `Blob` ; `book-form-bks` n'envoie `cover` que si `hasNewCover()`.
- **ADR** — `docs/adr/0013-le-navigateur-ne-contacte-plus-open-library.md`, au format de `0012`.
- **La modification affiche et enregistre sa couverture comme avant** — tient à la lecture (voir N1).
- **L'ISBN saisi est celui qui est enregistré** — `edit-book.spec.js` (deux tests) et les deux scénarios « ISBN corrigé » d'`isbn-lookup.spec.js` passent.
- **Critères permanents** — 12 scénarios, 12 tests `feat-12: …` (10 de bout en bout, 2 dans `IsbnLookupTest`) ; suites et lint ci-dessous ; aucune migration ; backend démarré par le harnais (`validate`) ; commentaires en anglais.

## Lint et tests

| Niveau | Commande | Résultat |
|---|---|---|
| lint | `npm run lint` (`web/`) | 0 erreur, 9 avertissements `no-console` préexistants ; Prettier OK |
| back (unitaires + intégration) | `cd server && ./mvnw -q test` | 408 / 408 (40 classes) — lancée seule ; un premier lancement en parallèle du bout en bout a donné 56 erreurs sans rapport avec la story (voir NOTES.md, `server/target` recompilé par le harnais) |
| bout en bout | `npm run test:e2e -- test/e2e/isbn-lookup.spec.js test/e2e/catalog-polish.spec.js test/e2e/edit-book.spec.js` | 18 / 18 |

---

## Constats

### Bloquants

Aucun.

### À corriger

Aucun.

### Notes

- **N1** — (tour 1, inchangée) Le critère « la modification affiche et enregistre sa couverture comme avant (les tests existants qui la couvrent passent) » n'a pas de test derrière lui : aucune spec de bout en bout ne change ni n'affiche la couverture d'un livre en modification. Il tient à la lecture du code (`toFormFormat`, `cover-upload-bks`, `BookService.updateBook` inchangés pour la couverture ; `cover` envoyé seulement si `coverChanged`). L'étape 7 de la vérification de bout en bout est la seule preuve.
- **N2** — (tour 1, inchangée) Écarts au plan sans effet sur le comportement : contrôle du faux Open Library sous `/__control/*` au lieu de `/__stub/*`, images sous `/b/id/<id>-M.jpg`, fixtures `open-library-cover-a.jpg` / `-b.jpg`, ISBN-10 calculé par le stub du backend ; `edit-book.spec.js` absent de la commande de l'étape 10 du plan, lancé ici.
- **N3** — (tour 1, toujours ouverte) L'entrée de `NOTES.md` « L'onglet « Fill Form » d'Add Book reçoit le livre de la dernière recherche par ISBN… il reçoit donc la couverture Open Library » (build US-06) contredit la décision de la spec. À la lecture, elle est fausse : `_switchTab('form')` crée un nouveau `book-form-bks` (gabarit d'onglet différent), puis `bookForm.reset()` met son `book` à `null` ; les rendus suivants de la vue ne le reposent pas (Lit ne réécrit une liaison que si la valeur liée change, et `this.book` de la vue ne change pas), donc `coverFromOpenLibrary` vaut `false`. Non reproduit par un test. À regarder pendant la vérification : ISBN lookup, puis onglet « Fill Form », enregistrer, pas de couverture. Si l'entrée se révèle juste, c'est une question de spec ; sinon, l'entrée est à retirer à la clôture.
- **N4** — Depuis le tour 1, `IsbnLookupService.coverPreview` attrape `OpenLibraryUnavailableException` sur le téléchargement de l'image : la fiche est rendue sans aperçu au lieu d'un 502. C'est ce que dit l'étape 3 du plan (« ou si son téléchargement échoue — la fiche est rendue quand même ») ; aucun test ne couvre ce cas (fiche servie, image coupée). Ni scénario ni critère ne l'exigent.

### Problèmes de spec

- **P1** — (tour 1, toujours ouvert : la spec n'a pas été modifiée depuis) Vérification de bout en bout, étapes 5 et 6 : elles ne peuvent pas aboutir telles qu'écrites. L'étape 3 a créé « Fantastic Mr. Fox » sous `9780140328721` ; `BookServiceImpl.checkIfBookAlreadyExists` refuse un titre **ou** un ISBN déjà présent (409 « Book already in store »). L'étape 5 refait l'ISBN lookup de `9780140328721` et ne change que l'ISBN : le titre est refusé. L'étape 6 saisit à la main un livre d'ISBN `9780140328721` : l'ISBN est refusé. Amendement possible : à l'étape 5, changer aussi le titre ; à l'étape 6, prendre un ISBN qu'Open Library connaît avec une couverture et qui n'est pas au catalogue, et attendre « aucune couverture » sur sa ligne.
- **P2** — (tour 1, toujours ouvert) Vérification de bout en bout, étape 4 : `9780000000002` est connu du vrai Open Library (« The three voices of poetry », consigné dans `NOTES.md`). Contre le vrai Open Library, l'étape donne un formulaire rempli, pas « No book with ISBN … was found ». Amendement possible : `9781111111111`, celui qu'utilise `catalog-polish.spec.js`.

---

## Tour précédent

| # | Statut | Preuve |
|---|---|---|
| B1 | résolu | `web/test/e2e/isbn-lookup.spec.js:91-96` : le filtre retient aussi toute requête dont `url.port === String(OPEN_LIBRARY_STUB_PORT)` ; une `cover.medium` du stub chargée par le `<img>` ferait donc échouer le test. Le test passe. |
| N1, N2 | inchangées | reprises ci-dessus. |
| N3 | toujours ouverte | reprise ci-dessus, avec l'analyse. |
| P1, P2 | toujours ouverts | la spec date de 17:58, la revue du tour 1 de 18:54 : pas d'amendement depuis. |
