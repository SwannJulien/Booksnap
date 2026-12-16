# US-04 — Plan d'implémentation

[← Spec](US-04-couverture-fichier-demo-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin à travers le
> code tel qu'il était le 16/12/2026 et pourra être supprimé une fois la story livrée.

## État des lieux

- **Le mode démo côté serveur** : `DemoProperties` (`server/src/main/java/net/booksnap/domain/demo/DemoProperties.java`,
  `booksnap.demo.enabled`). US-03 l'utilise par `DemoAccountGuard.refuseChangesTo`, appelé en
  tête des méthodes de contrôleur, et répond 423 par `DemoAccountChangeRefusedException` →
  `GlobalExceptionHandler.handleDemoAccountChangeRefused` (`ApiError`, `HttpStatus.LOCKED`).
- **Le refus ne peut pas vivre dans `CoverServiceImpl.uploadCoverImage`** :
  `OpenLibraryCoverImporter.importCover` (`server/src/main/java/net/booksnap/domain/openlibrary/service/OpenLibraryCoverImporter.java:34`)
  enregistre la couverture Open Library par cette même méthode. Un refus placé dans le service
  refuserait aussi le chemin d'US-06, que la spec garde ouvert en démo. Le seul point qui ne
  voit que les fichiers choisis est `CoverController.uploadCoverImage` (`POST /api/v1/covers`).
- **`DELETE /api/v1/covers/{isbn}`** : `CoverController.deleteCoverImage`, la règle
  `.requestMatchers(HttpMethod.DELETE, "/api/v1/covers/*")` de `SecurityConfig.authorize`
  (bloc « Covers »), `server/API/CoverController/deleteCover.bru`, la ligne `DELETE` de
  `folder.bru`. Ni le front (`web/src/api/cover.js` n'a pas de `deleteCover`) ni le serveur
  n'appellent la route. **Un test l'appelle** : `ApiAuthorizationMatrixTest` (ligne
  `Arguments.of(HttpMethod.DELETE, "/api/v1/covers/" + ABSENT_ISBN, STAFF)`), contrairement à
  ce que dit la spec (« ni les tests »). `CoverService.deleteCoverImage` sert à
  `CoverServiceImpl.moveCoverImage`, appelé par `BookServiceImpl.followCover` : il reste.
- **Une fois la règle retirée, `anyRequest().authenticated()` s'applique** à `DELETE /api/v1/covers/*` :
  tout compte connecté (élève compris) passe la sécurité, et c'est le dispatcher qui répond.
  Comme `GET /api/v1/covers/{isbn}` existe, la réponse est `HttpRequestMethodNotSupportedException`,
  attrapée aujourd'hui par `handleGeneralException` (500, `log.error`). Sans session : 401 ;
  sans jeton CSRF : 403 par `CsrfFilter`.
- **`GlobalExceptionHandler` n'hérite pas de `ResponseEntityExceptionHandler`** : le
  `@ExceptionHandler(Exception.class)` passe avant le `DefaultHandlerExceptionResolver` de
  Spring, qui aurait répondu 405. Un handler dédié est nécessaire.
- **Front** : `cover-upload-bks` (`web/src/features/cover/cover-upload-bks/cover-upload-bks.js`)
  rend toujours `<input id="cover-upload" type="file">` (caché par `.cover-input`) et
  `_handleUploadClick` le clique. Le composant est rendu par `book-form-bks`, qui sert à
  **trois** formulaires : Add Book (`add-book-view`, les trois onglets), la modale « Update
  Book » de `catalog-view` et sa modale « Add New Book » (`_createModalTpl`, bouton « New
  Book »). La spec en compte deux ; en changeant le composant, les trois ont le même
  comportement, ce qui est le sens de la décision (« à l'ajout comme à la modification »).
- **Lecture du mode démo** : `getDemoMode()` (`web/src/api/demo.js`), appelée aujourd'hui par
  `login-view._loadDemoAccounts` seulement, dans `connectedCallback`, avec repli « hors mode
  démo » en cas d'échec. `/api/v1/demo-mode` est dans `SELF_REPORTING_PATHS` (`web/src/api/http.js`).
- **Un envoi refusé en démo** (lecture du mode échouée) remonte déjà comme les autres échecs de
  couverture : `uploadCover` lève une `Error` avec `status`, `BookService.createBook` la range
  dans `coverError`, `create-book-bks` affiche « The book was created, but its cover could not
  be saved. », `catalog-view._handleUpdateSubmit` affiche `updateError`. Rien à changer.
- **Changement d'ISBN** : `book-form-bks._handleSubmit` n'envoie plus l'ancien ISBN quand le
  champ a changé (corrigé par US-06, couvert par `web/test/e2e/edit-book.spec.js`) ;
  `BookServiceImpl.followCover` → `moveCoverImage` passe par le service, pas par la route :
  la démo ne le touche pas.
- **Jeu de démo** : la base `booksnap_e2e_demo` charge `covers.sql` et `demo-covers.sql` ;
  aucun livre n'y porte 9780140328721 ni 9780747532699.

---

## Choix de conception

Aucun. Le refus suit le schéma d'US-03 (contrôle en tête du contrôleur, exception dédiée,
423, `ApiError`) ; le composant lit le mode démo comme `login-view`.

---

## Test map

Tous les tests portent `feat-12: <titre anglais du scénario>` dans leur `@DisplayName` ou leur
titre Playwright. Les tests du backend tournent contre la base de développement chargée du jeu
de démo, en `@Transactional` (rollback). Les tests de bout en bout du mode démo tournent sur
l'instance démo du harnais : `test.use({ baseURL: \`http://127.0.0.1:${DEMO_FRONTEND_PORT}\` })`
(`web/test/e2e/support/harness.js`), base `booksnap_e2e_demo`, connexion par le bouton « Sign
in as Librarian » de `/login` (comme `signInAs` dans `demo-account-protection.spec.js`) ; ceux
hors mode démo sur l'instance habituelle, `signIn(page, ACCOUNTS.librarian)`
(`support/sign-in.js`). Open Library est le faux du harnais, programmé par
`support/open-library.js` (`resetOpenLibrary`, `openLibraryKnows`, `openLibraryCover`,
`storedCover`, `uniqueIsbn13`) — jamais par `page.route`. Les bases de bout en bout sont
partagées par toutes les specs : ISBN par `uniqueIsbn13()`, titres par `uniqueTitle()`
(`support/lifecycle-fixtures.js`) — la création d'un livre refuse un titre ou un ISBN déjà
présent.

Éléments de l'interface utilisés :

- Zone de couverture : `book-form-bks cover-upload-bks` ; son bouton
  `getByRole('button', { name: 'Change Cover' })` ; le champ fichier
  `cover-upload-bks input[type=file]` (absent en mode démo) ; le refus est le texte
  « Covers cannot be changed in demo mode. » dans `cover-upload-bks`, sous le bouton ;
  l'absence de couverture `cover-upload-bks p.no-cover` (« No cover available ») ; une
  couverture affichée `cover-upload-bks img.cover-preview`.
- Ajout : `/add`, onglets `getByRole('button', { name: 'Fill Form' })` et `{ name: 'Enter ISBN' }`,
  `getByPlaceholder('Enter ISBN here')`, `{ name: 'Submit ISBN' }` ; dans `book-form-bks` :
  `#type` (option « Fiction »), `#libraryId` (option « Primary », présente dans les deux bases),
  `#sectionName`, bouton `{ name: 'Submit', exact: true }` ; succès : « Book successfully
  created! ». Les aides `lookUp`, `fillCopyDetails`, `submitBook` de
  `web/test/e2e/isbn-lookup.spec.js` font exactement cela (locales à ce fichier : les déplacer
  dans `support/` si on les réutilise).
- Modification : `searchCatalogFor(page, title)`, `bookRow(page, title)` → bouton « More
  actions » → `menuitem` « Update book » → `getByRole('dialog', { name: 'Update Book' })`,
  champ `#isbn`, bouton « Update Book » (cf. `openUpdateForm` / `saveUpdate` de
  `web/test/e2e/edit-book.spec.js`). « Update Book » reste désactivé tant qu'aucun champ n'a
  reçu de saisie : remplir `#isbn` suffit.
- Ligne du catalogue : `bookRow(page, title).getByRole('img', { name: 'Book cover' })`.
- « Aucun sélecteur ne s'ouvre » : aucun événement `filechooser` sur la page après le clic
  (écouter `page.on('filechooser')`, ou `page.waitForEvent('filechooser', { timeout })` qui
  doit expirer). « Un sélecteur s'ouvre » : `page.waitForEvent('filechooser')` déclenché par le
  clic.

Créer un livre avec une couverture sur l'instance démo (l'envoi de fichier y est refusé) :
`POST /api/v1/books` par `page.request` avec l'en-tête `X-XSRF-TOKEN` (`csrfToken(page)`),
corps `{ title, isbn13, isFiction: true, genres: [], authors: [...], libraryId: 1, sectionName }`
(cf. `createBookWithBothIsbns` de `edit-book.spec.js` ; un auteur sans chiffre), puis
`openLibraryKnows(isbn13, { title, cover: 'a' })` et
`POST /api/v1/covers/open-library?isbn=<isbn13>` par `page.request` avec le jeton CSRF
(201). La couverture enregistrée vaut alors `openLibraryCover('a')`.

| Scenario | Level | Test file | Drives | Setup |
|---|---|---|---|---|
| en mode démo, « Change Cover » du formulaire d'ajout affiche le refus au lieu d'ouvrir un sélecteur de fichier — `feat-12: in demo mode, Change Cover in the add form shows the refusal instead of opening a file picker` | end-to-end | `web/test/e2e/covers.spec.js` (nouveau ; `describe` en mode démo) | `/add` → « Fill Form » → « Change Cover » ; le texte du refus, `p.no-cover`, l'absence de `input[type=file]` dans `cover-upload-bks` | Instance démo ; « Sign in as Librarian » |
| en mode démo, « Change Cover » du formulaire de modification affiche le refus au lieu d'ouvrir un sélecteur de fichier — `feat-12: in demo mode, Change Cover in the edit form shows the refusal instead of opening a file picker` | end-to-end | `web/test/e2e/covers.spec.js` (mode démo) | catalogue → « Update book » → « Change Cover » dans le dialogue ; le refus, `img.cover-preview` toujours visible, pas de `input[type=file]` | Instance démo ; « Sign in as Librarian » ; un livre créé avec une couverture (recette ci-dessus) |
| en mode démo, le serveur refuse une couverture envoyée depuis un fichier — `feat-12: in demo mode, the server refuses a cover sent from a file` | back integration | `server/src/test/java/net/booksnap/domain/cover/api/CoverApiDemoModeTest.java` (nouveau) | `POST /api/v1/covers?isbn=9780140328721`, corps : octets d'un JPEG, `Content-Type: image/jpeg`, `.with(csrf())`. Attendu : 423, corps `ApiError` (`status` 423, `message` « Covers cannot be changed in demo mode. »), ligne `cover` inchangée (`SELECT image, content_type, last_modified_date FROM cover WHERE isbn = ?` avant/après, après `entityManager.flush()`) | `@SpringBootTest(properties = "booksnap.demo.enabled=true")` (exactement la chaîne de `DemoAccountProtectionTest`, pour partager son contexte), `@AutoConfigureMockMvc`, `@Transactional`. Demo Librarian : `user("librarian@example.com").roles("LIBRARIAN")`. Couverture posée par `INSERT INTO cover (isbn, image, content_type) VALUES (?, ?, 'image/jpeg') ON CONFLICT (isbn) DO UPDATE SET image = EXCLUDED.image` (une couverture validée peut exister). JPEG : `OpenLibraryStub.jpeg()` (`server/src/test/java/net/booksnap/domain/openlibrary/OpenLibraryStub.java`) |
| en mode démo, un livre ajouté par ISBN lookup reçoit sa couverture Open Library — `feat-12: in demo mode, a book added by ISBN lookup gets its Open Library cover` | end-to-end | `web/test/e2e/covers.spec.js` (mode démo) | `/add` → « Enter ISBN » → ISBN → « Submit ISBN » ; `img.cover-preview` et « Change Cover » visibles ; `#type`, `#libraryId`, `#sectionName`, « Submit » ; pas de `create-book-bks p.cover-warning` ; `storedCover(page, isbn)` = `openLibraryCover('a')` ; image « Book cover » dans la ligne du catalogue | Instance démo ; `resetOpenLibrary()` puis `openLibraryKnows(uniqueIsbn13(), { title: uniqueTitle(...), authors: ['Roald Dahl'], cover: 'a' })` ; « Sign in as Librarian » |
| en mode démo, « Change Cover » n'ouvre pas de sélecteur tant que le mode n'est pas connu — `feat-12: in demo mode, Change Cover opens no file picker while the mode is not known yet` | end-to-end | `web/test/e2e/covers.spec.js` (mode démo) | `/add` → « Fill Form » → « Change Cover » pendant que la réponse de `GET /api/v1/demo-mode` est retenue ; aucun `filechooser` | Instance démo ; « Sign in as Librarian » **puis** `page.route('**/api/v1/demo-mode', ...)` qui retient la réponse jusqu'à la fin du test (c'est notre API, pas Open Library : `page.route` est permis ici). L'écran de connexion lit aussi ce endpoint : poser la route après la connexion |
| hors mode démo, « Change Cover » ouvre un sélecteur de fichier dans les deux formulaires — `feat-12: outside demo mode, Change Cover opens a file picker in both forms` | end-to-end | `web/test/e2e/covers.spec.js` (`describe` hors mode démo, instance habituelle) | `/add` → « Fill Form » → « Change Cover » → `filechooser` ; puis catalogue → « Update book » d'un livre → « Change Cover » → `filechooser` ; le texte du refus jamais présent | Instance habituelle ; `signIn(page, ACCOUNTS.librarian)` ; un livre créé par `createBook(page, ...)` (`support/lifecycle-fixtures.js`) |
| hors mode démo, le serveur accepte une couverture envoyée depuis un fichier — `feat-12: outside demo mode, the server accepts a cover sent from a file` | back integration | `server/src/test/java/net/booksnap/domain/cover/api/CoverApiTest.java` (nouveau) | `POST /api/v1/covers?isbn=9780140328721`, corps JPEG, `Content-Type: image/jpeg`, `.with(csrf())`. Attendu : 201 ; `SELECT image FROM cover WHERE isbn = ?` (après `entityManager.flush()`) = les octets envoyés | `@SpringBootTest` sans propriété, `@AutoConfigureMockMvc`, `@Transactional` ; `user("librarian@example.com").roles("LIBRARIAN")` ; JPEG `OpenLibraryStub.jpeg()` |
| la suppression d'une couverture par l'API n'existe plus — `feat-12: deleting a cover through the API no longer exists (demo mode)` et `(outside demo mode)` | back integration | les deux classes ci-dessus, un test chacune | `DELETE /api/v1/covers/9780140328721` `.with(csrf())` comme bibliothécaire. Attendu : 405 ; corps `ApiError` (`status` 405, `path`), sans champ `trace` ni nom d'exception ; la ligne `cover` existe toujours | Couverture posée par l'`INSERT … ON CONFLICT` ci-dessus ; mêmes contextes que les deux scénarios précédents |
| en mode démo, la couverture d'un livre suit toujours un changement d'ISBN — `feat-12: in demo mode, a book's cover still follows a change of ISBN` | end-to-end | `web/test/e2e/covers.spec.js` (mode démo) | catalogue → « Update book » → `#isbn` rempli d'un nouvel ISBN-13 → « Update Book » ; `storedCover(page, nouveau)` = `openLibraryCover('a')` ; image « Book cover » dans la ligne du livre | Instance démo ; « Sign in as Librarian » ; livre créé avec une couverture (recette ci-dessus), ISBN et nouvel ISBN par `uniqueIsbn13()` |

### Existing tests this story changes

| Test | Asserts today | Superseded by |
|---|---|---|
| `server/src/test/java/net/booksnap/config/ApiAuthorizationMatrixTest.java` — `enforcesThePermissionMatrix`, ligne `DELETE /api/v1/covers/9999999999999` | `DELETE /api/v1/covers/*` est réservé au personnel (élève : 403). Une fois la règle retirée, l'élève passe la sécurité et reçoit 405 : la ligne échoue. Retirer la ligne, et passer « The 55 business endpoints » de la Javadoc de `permissionMatrix` à 54 | la suppression d'une couverture par l'API n'existe plus |

### Not automated

Aucun.

---

## Steps

### 1. `DELETE` sur une route qui ne l'accepte pas répond 405

`server/src/main/java/net/booksnap/exception/GlobalExceptionHandler.java` : un handler pour
`org.springframework.web.HttpRequestMethodNotSupportedException`, au même format que les
autres (`ApiError`, `request.getRequestURI()`), statut `HttpStatus.METHOD_NOT_ALLOWED`, message
fixe (par exemple « Method not allowed ») — jamais `ex.getMessage()`, par la règle du fichier.
Poser l'en-tête `Allow` à partir de `ex.getSupportedHttpMethods()` (obligatoire avec un 405 ;
le `DefaultHandlerExceptionResolver` de Spring le faisait). Pas de `log.error` : au plus un
`log.info` avec le chemin, comme `handleUnreadableBody`.

```java
@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
public ResponseEntity<ApiError> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex, HttpServletRequest request)
```

Vaut pour toute l'API, pas seulement les couvertures — c'est le sens de la décision.

### 2. Supprimer `DELETE /api/v1/covers/{isbn}`

- `CoverController` : retirer `deleteCoverImage` (et l'import devenu inutile, s'il y en a).
- `SecurityConfig.authorize` : retirer la ligne `HttpMethod.DELETE, "/api/v1/covers/*"`.
- `server/API/CoverController/deleteCover.bru` : supprimer le fichier.
- `server/API/CoverController/folder.bru` : retirer la ligne `DELETE /covers/{isbn}`.
- **Ne pas toucher** `CoverService.deleteCoverImage` / `CoverServiceImpl.deleteCoverImage` :
  `moveCoverImage` l'appelle.

`ApiAuthorizationMatrixTest` échoue sur sa ligne `DELETE /api/v1/covers/…` dès ce pas (élève :
405 au lieu de 403). C'est attendu : le test-writer la retire (voir la test map).

### 3. Refuser `POST /api/v1/covers` en mode démo

- `server/src/main/java/net/booksnap/exception/cover/CoverChangeRefusedException.java` :
  `RuntimeException`, message fixe « Covers cannot be changed in demo mode. », comme
  `DemoAccountChangeRefusedException`.
- `GlobalExceptionHandler` : `handleCoverChangeRefused`, 423 `HttpStatus.LOCKED`, `ApiError`,
  `ex.getMessage()` — placé à côté de `handleDemoAccountChangeRefused`, dont le commentaire
  (ni 403 ni 409) vaut aussi pour lui.
- `CoverController` : injecter `DemoProperties` ; **première instruction** de
  `uploadCoverImage` : si `demoProperties.enabled()`, lever `CoverChangeRefusedException`.
  Le refus est dans le contrôleur et nulle part ailleurs : `CoverServiceImpl.uploadCoverImage`
  est aussi le chemin d'`OpenLibraryCoverImporter`, que la démo garde (scénario « un livre
  ajouté par ISBN lookup reçoit sa couverture Open Library »). Un commentaire d'une ligne sur
  ce point est justifié : c'est la contrainte que le code ne dit pas.
- `server/API/CoverController/uploadCover.bru` : dans `docs`, « 423 in demo mode
  (`booksnap.demo.enabled`), before anything is stored: covers come from Open Library only ».
  Éventuellement la même mention dans `folder.bru`.

Aucun test ne construit `CoverController` à la main : la nouvelle dépendance ne casse rien.

### 4. « Change Cover » lit le mode démo

`web/src/features/cover/cover-upload-bks/cover-upload-bks.js` :

- importer `getDemoMode` (`../../../api/demo.js`) ;
- état `_demoMode` (`{ state: true }`), `null` tant que la réponse n'est pas arrivée, puis
  `true` / `false` ; état `_refusalShown` ;
- `connectedCallback` : `super.connectedCallback()` puis lecture asynchrone ; en cas d'échec,
  `_demoMode = false` (comme `login-view._loadDemoAccounts`) ;
- `render` : le `<input type="file">` n'est rendu **que si `_demoMode === false`** (critère :
  non rendu en démo, pas seulement caché) ; sous le bouton, si `_refusalShown`, un
  `<p class="cover-refusal">Covers cannot be changed in demo mode.</p>` ;
- `_handleUploadClick` : `true` → `_refusalShown = true` ; `false` → clic sur l'input ; `null`
  → rien.

`reset()` et `_handleCoverChange` lisent déjà l'input avec une garde `if (input)` / via
l'événement : rien à changer. Style `.cover-refusal` dans `cover-upload-bks-styles.js`, sur
le modèle de `.cover-warning` (`color: var(--clr-warning); font-size: var(--step--1)`).

**Ne pas mettre en cache le mode démo au niveau du module** : la vérification de bout en bout
(pas 6) redémarre le backend hors démo sans recharger la page ; un cache dirait encore
« démo ». Une lecture par composant connecté — `book-form-bks` recrée le composant à chaque
ouverture de formulaire et après chaque spinner — suit le serveur.

### 5. Vérifier

`npm run lint` (puis `npm run format` si besoin) dans `web/` ; `./mvnw -q test` depuis
`server/` ; puis, **après** la suite du backend et pas en parallèle (NOTES, review US-06),
`npm run test:e2e -- test/e2e/covers.spec.js test/e2e/isbn-lookup.spec.js test/e2e/edit-book.spec.js`
dans `web/` (les deux derniers gardent les chemins hors démo de la couverture).

---

## Acceptance criteria trace

| Spec criterion | Step |
|---|---|
| Le front lit le mode démo par la lecture d'US-02, aucun nouvel endpoint | 4 |
| En démo, le champ fichier n'est pas rendu | 4 |
| Refus de `POST /api/v1/covers` en démo avant toute écriture, 423, `ApiError` | 3 |
| Handler de `HttpRequestMethodNotSupportedException` (405, sans trace) | 1 |
| Route `DELETE`, sa règle `SecurityConfig` et `deleteCover.bru` supprimées ; `CoverService.deleteCoverImage` reste | 2 |
| `uploadCover.bru` mentionne le 423 ; `folder.bru` ne liste plus `DELETE` | 2, 3 |
| Tests de bout en bout du mode démo sur `:5181`, Open Library simulé côté serveur | test map (`covers.spec.js`, `describe` démo) |
| Critères permanents | 5 |

Aucun pas sans critère : le message du handler 405 et l'en-tête `Allow` servent le critère 4.

---

## Where this is likely to break

- **`ApiAuthorizationMatrixTest` après le pas 2** : « DELETE /api/v1/covers/9999999999999 must
  refuse user » — attendu 403, reçu 405. La ligne de la matrice doit partir avec la règle.
- **Le 405 qui reste 500** si le handler du pas 1 n'est pas pris : vérifier que le type
  importé est `org.springframework.web.HttpRequestMethodNotSupportedException` (pas une classe
  homonyme). Dans les logs, un « Unhandled exception on /api/v1/covers/… » signale le 500.
- **Le test du 405 sans `.with(csrf())`** reçoit 403 de `CsrfFilter`, avant toute route.
- **Un refus placé dans le service** fait passer le scénario 423 et casse en silence
  l'ISBN lookup en démo : `POST /api/v1/covers/open-library` répondrait 423 et le livre serait
  enregistré avec l'avertissement de couverture. Le scénario « un livre ajouté par ISBN
  lookup… » le voit (`p.cover-warning` présent, `storedCover` nul).
- **Le test « tant que le mode n'est pas connu »** : si la route Playwright est posée avant la
  connexion, l'écran de connexion n'affiche pas « Sign in as Librarian » (il attend la même
  réponse). La poser après.
- **Un `@RequestParam String isbn` manquant** répond 500 avant le refus
  (`MissingServletRequestParameterException`, CLAUDE.md) : les tests envoient toujours `isbn`.
- **Contexte Spring des tests démo** : une chaîne `properties` différente de celle de
  `DemoAccountProtectionTest` démarre un contexte de plus (plus lent, pas faux).

---

## Problems found in the spec

- **Prémisse inexacte, sans effet sur le comportement** : « `DELETE /api/v1/covers/{isbn}` …
  ni le front, ni les tests » — `ApiAuthorizationMatrixTest` l'appelle (ligne de la matrice
  des permissions). Le plan la retire (Existing tests this story changes). Rien à amender pour
  construire ; à corriger dans le tableau « Les routes des couvertures » si l'on tient à
  l'exactitude.
- **Trois formulaires, pas deux** : `catalog-view` a aussi une modale « Add New Book » (bouton
  « New Book ») qui rend `book-form-bks`. Le changement étant dans `cover-upload-bks`, elle
  aura le même comportement que les deux autres, ce que la décision vise. Aucun test dédié :
  la spec ne la nomme pas.
