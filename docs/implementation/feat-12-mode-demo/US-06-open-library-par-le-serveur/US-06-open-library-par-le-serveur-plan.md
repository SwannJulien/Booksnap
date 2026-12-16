# US-06 — Plan d'implémentation

[← Spec](US-06-open-library-par-le-serveur-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin à travers le
> code tel qu'il était le 16/12/2026 et pourra être supprimé une fois la story livrée.

## État des lieux

- **Le serveur n'a aucun client HTTP sortant.** Spring Boot 3.4.4 (`spring-boot-starter-web`) :
  `RestClient` et `JdkClientHttpRequestFactory` sont disponibles sans dépendance nouvelle ;
  `com.sun.net.httpserver.HttpServer` (JDK 17) l'est pour un faux Open Library dans les tests.
  `@ConfigurationPropertiesScan` est posé sur `BooksnapApplication` ; le modèle à suivre pour
  des propriétés est `DemoProperties` (record `@ConfigurationProperties("booksnap.demo")`).
- **L'ISBN lookup** : `web/src/api/openLibrary.js` (`fetchBookByIsbn`, seul fichier du front
  qui contient `openlibrary.org`), appelé par `BookService.fetchByIsbn`
  (`web/src/api/bookService.js`), qui rend la fiche **au format Open Library** à
  `add-book-view._fetchBookByIsbn` (onglets Scan Barcode et Enter ISBN). Une erreur
  `notFound` donne « No book with ISBN … », toute autre « Open Library could not be
  reached… » (`_lookupFailureTpl`). Ces deux messages et `_fillInManually` ne changent pas.
- **Le formulaire** `book-form-bks` lit `title`, `authors[].name`, `publish_date`,
  `publishers[0]`, `identifiers.isbn_10[0] || identifiers.isbn_13[0]` (l'ISBN-10 est affiché
  s'il existe), `number_of_pages`, et passe `book.cover.medium` à `cover-upload-bks`
  (`.coverUrl`), qui l'affiche dans un `<img>` ou affiche « No cover available ». En
  modification, `toFormFormat` (`web/src/utils/bookMapper.js`) produit ce même format, avec
  `cover.medium` = l'object URL de la couverture servie par `GET /api/v1/covers/{isbn}`.
- **L'enregistrement** : `book-form-bks._handleSubmit` émet `book-submit` avec
  `{ bookData, cover: coverUpload.getCover(), coverChanged, mode }` ; `getCover()` rend le
  fichier choisi **ou l'URL affichée**. `add-book-view._handleBookSubmit` et
  `catalog-view._handleCreateSubmit` (modale « Add New Book » du catalogue, saisie à la main)
  appellent `create-book-bks.submitBook(bookData, cover)` → `BookService.createBook`, qui crée
  le livre puis `uploadCover(cover, primaryIsbn)` (`web/src/api/cover.js`) : une chaîne est
  téléchargée par le navigateur (`fetch(coverSource)`) et renvoyée à `POST /api/v1/covers`.
  Un échec pose `response.coverError` ; `create-book-bks` affiche alors « The book was
  created, but its cover could not be saved. » (texte fixe, le message n'est pas montré).
- **La modification** (`catalog-view._handleUpdateSubmit` → `BookService.updateBook`) n'envoie
  une couverture que si `coverChanged` : toujours un fichier. Elle n'est touchée que par la
  prise en compte d'un ISBN corrigé (étape 7). Quand l'ISBN change, `BookServiceImpl.followCover`
  déplace déjà la couverture : comportement existant, conservé, et hors de cette story (US-04).
- **Côté serveur** : `CoverServiceImpl.uploadCoverImage(bytes, contentType, isbn)` refuse une
  image vide, plus grande que `booksnap.cover.max-size-bytes` ou d'un type non `image/*`
  (`BadRequestException` → 400) et remplace une couverture existante. `BookServiceImpl.addBook` est `@Transactional` ;
  `checkIfBookAlreadyExists` refuse un ISBN **ou un titre** déjà présent (409).
- **Sécurité** : `SecurityConfig.authorize`, une règle par méthode + chemin ;
  `ApiAuthorizationMatrixTest` appelle **réellement** chaque endpoint avec chaque rôle
  autorisé : un endpoint qui contacte Open Library le contacterait depuis la suite de tests.
  `GlobalExceptionHandler` n'a pas de handler pour `ConstraintViolationException` ni pour
  `MissingServletRequestParameterException` : une contrainte sur un `@PathVariable` ou un
  `@RequestParam` absent donne 500.
- **Harnais de bout en bout** : `web/playwright.config.js` démarre deux backends par
  `server/scripts/run-e2e-backend.sh`, qui ajoute `BOOKSNAP_E2E_BACKEND_ARGS` aux arguments
  Spring. Aucun faux Open Library ; le seul test concerné simule dans le navigateur
  (`page.route`, `catalog-polish.spec.js`).
- **Un ISBN corrigé dans le formulaire est ignoré** (contexte amendé de la spec) :
  `book-form-bks._handleSubmit` recopie `this.book.identifiers.isbn_10[0]` / `isbn_13[0]`, et
  `mapBookFormData` (`web/src/utils/formDataMapper.js`) ne range l'ISBN saisi que dans un
  champ encore vide. Reproduit : après la recherche de `9780140328721`, saisir `9780747532699`
  envoie `isbn13: 9780140328721` ; même résultat en modification d'un livre qui a un ISBN-13.
  En modification, le formulaire affiche l'ISBN-10 s'il existe (`toFormFormat` →
  `identifiers.isbn_10[0] || isbn_13[0]`).

---

## Choix de conception

- **La couverture Open Library est enregistrée par un endpoint à elle,
  `POST /api/v1/covers/open-library?isbn=`, que le front appelle après la création du livre**,
  là où il appelait `POST /api/v1/covers` avec les octets. Le serveur interroge Open Library
  pour cet ISBN, télécharge la couverture et l'enregistre (201), ou répond 204 s'il n'y en a
  pas. Rejeté : un indicateur `coverFromOpenLibrary` dans `POST /api/v1/books` et un champ
  de résultat dans `CreateBookResponse` — un seul appel, mais le contrat de création change,
  un appel réseau sortant se fait juste après la transaction de `addBook` dans le contrôleur,
  et l'échec de couverture se mêle à la réponse de création. L'endpoint séparé garde le
  déroulé d'aujourd'hui (créer, puis couverture, `coverError` si elle échoue) et ne change
  pas `POST /books`. Revenir en arrière : un endpoint à retirer, `BookService.createBook` à
  réécrire. Stories suivantes : **US-04** refuse `POST /api/v1/covers` en démo et doit
  laisser passer celui-ci (sa décision « la couverture Open Library reste enregistrée en
  démo »). Contrainte pour US-04 : le refus se pose dans `CoverController.uploadCoverImage`
  (la route), **pas** dans `CoverServiceImpl.uploadCoverImage`, que l'import réutilise ; sinon
  l'import est refusé aussi.

- **L'aperçu de la couverture arrive dans la réponse de l'ISBN lookup, en data URL**
  (`coverPreview: "data:image/jpeg;base64,…"`, ou `null`). Le serveur télécharge l'image
  pendant la recherche, une fois ; le front l'affiche dans le même `<img>`. Rejeté : un
  second endpoint `GET /api/v1/isbn-lookup/{isbn}/cover` servi en binaire — un `<img>`
  vers le serveur, mais le serveur télécharge alors l'image une deuxième fois, et la réponse
  de la recherche ne dit plus d'elle-même s'il y a une couverture. Coût : environ 4/3 de
  la taille de l'image en JSON (au plus ~2,7 Mo, la limite de 2 Mo s'appliquant aussi à
  l'aperçu). Revenir en arrière : un endpoint de plus, une ligne du mapper front.
  Stories suivantes : aucune contrainte.

Pas d'ADR à proposer en plus de celui que la spec exige (étape 9).

---

## Test map

Open Library est simulé partout ; aucun test ne contacte openlibrary.org.

**Bout en bout** : un faux Open Library (`web/test/e2e/support/open-library-stub.js`, port
`OPEN_LIBRARY_STUB_PORT` = 8190 dans `web/test/e2e/support/harness.js`) est démarré par
Playwright avant les backends ; les deux backends du harnais (`:8180` et la démo `:8181`)
l'interrogent. Il est programmé depuis le test par `web/test/e2e/support/open-library.js` :

- `resetOpenLibrary()` — tout ISBN redevient inconnu, Open Library répond ; à appeler en
  `beforeEach`.
- `openLibraryKnows(isbn, { title, authors, numberOfPages, cover })` — `authors` : tableau de
  noms ; `cover` : `'a'`, `'b'` (deux JPEG distincts), `'oversized'` (image de plus de 2 Mo)
  ou `null` (pas de couverture). La fiche n'expose que l'ISBN-13 (le formulaire affiche donc
  l'ISBN-13).
- `openLibraryUnreachable()` — le faux Open Library coupe chaque connexion sans répondre.
- `openLibraryCover(name)` — `Buffer` des octets de la couverture `'a'` ou `'b'`.
- `storedCover(page, isbn)` — `Buffer` de `GET /api/v1/covers/{isbn}` avec la session de
  `page`, ou `null` sur 404.
- `uniqueIsbn13()` — un ISBN-13 jamais utilisé (`978` + 10 chiffres aléatoires).

`web/test/e2e/edit-book.spec.js` n'utilise pas le faux Open Library (la modification ne fait
pas d'ISBN lookup) ; il prend `uniqueIsbn13()` dans `support/open-library.js`.

Contraintes du jeu partagé `booksnap_e2e` : une couverture enregistrée y reste et un livre ne
se crée pas deux fois sous le même ISBN **ni sous le même titre** (409 « Book already in
store »). Chaque test utilise donc `uniqueIsbn13()` à la place des ISBN de la spec, et un titre
unique (`uniqueTitle` de `support/lifecycle-fixtures.js`). Les noms d'auteur ne contiennent
**pas de chiffres** : le motif du champ Author les refuse et « Submit » reste désactivé.
Le fichier JPEG choisi par l'utilisateur : `web/test/e2e/fixtures/upload-cover.jpg`.

Éléments de l'écran : route `/add` ; onglets « Enter ISBN », « Fill Form » ; champ
placeholder « Enter ISBN here », bouton « Submit ISBN » ; `role=alert` du message d'échec et
bouton « Fill in the details manually » ; dans `book-form-bks` : `#title`, `#authors`,
`#numberOfPages`, `#isbn`, `#type` (Fiction), `#libraryId`, `#sectionName`, bouton « Submit » ;
dans `cover-upload-bks` : `img.cover-preview`, `p.no-cover` (« No cover available »), bouton
« Change Cover », `input#cover-upload` (`setInputFiles`) ; la fenêtre de `create-book-bks` :
« Book successfully created! », `p.cover-warning`. Catalogue : `searchCatalogFor`, `bookRow`
de `support/lifecycle-fixtures.js`.

**Backend** : `server/src/test/java/net/booksnap/domain/openlibrary/OpenLibraryStub.java`,
un `com.sun.net.httpserver.HttpServer` sur un port libre, démarré dans un champ `static` de
la classe de test et branché par `@DynamicPropertySource`
(`booksnap.open-library.url` → `stub.url()`, `booksnap.open-library.timeout` → `500ms`).
API : `start()`, `url()`, `reset()`, `knows(isbn, title, byte[] coverOrNull)`,
`unreachable()` (ferme la connexion sans réponse), `respondAfter(Duration)`,
`requestCount()`. Classes `@SpringBootTest @AutoConfigureMockMvc @Transactional`, comptes par
`with(user("…").roles("LIBRARIAN"|"USER"))`, écritures avec `csrf()`. Sans
`@DynamicPropertySource`, un test pointe sur une adresse fermée (étape 1) : Open Library est
« injoignable », jamais le vrai.

| Scénario | Niveau | Fichier de test | Pilote | Mise en place |
|---|---|---|---|---|
| l'ISBN lookup remplit le formulaire et montre la couverture sans que le navigateur contacte Open Library | end-to-end | `web/test/e2e/isbn-lookup.spec.js` | `/add` → « Enter ISBN » → ISBN → « Submit ISBN » ; lit `#title`, `#authors`, `#numberOfPages`, `#isbn`, `img.cover-preview` ; `page.on('request')` collecte les hôtes contactés par le navigateur (aucun `openlibrary.org` / `covers.openlibrary.org`) | `signIn(page, ACCOUNTS.librarian)` ; `openLibraryKnows(isbn, { title: uniqueTitle('Fantastic Mr. Fox'), authors: ['Roald Dahl'], numberOfPages: 96, cover: 'a' })` |
| un livre ajouté par ISBN lookup reçoit la couverture Open Library de son ISBN | end-to-end | `web/test/e2e/isbn-lookup.spec.js` | lookup, puis `#type` Fiction, `#libraryId`, `#sectionName`, « Submit » ; « Book successfully created! » sans `p.cover-warning` ; `storedCover(page, isbn)` égal à `openLibraryCover('a')` ; `searchCatalogFor` + `bookRow` montre une image | idem, `cover: 'a'` |
| un ISBN inconnu d'Open Library propose de remplir le formulaire à la main | end-to-end | `web/test/e2e/catalog-polish.spec.js` (test existant réécrit, voir plus bas) | `/add` → « Enter ISBN » → ISBN → « Submit ISBN » ; texte de `role=alert` ; « Fill in the details manually » → `#isbn` a la valeur | `resetOpenLibrary()` (ISBN inconnu) ; plus de `page.route` |
| un Open Library injoignable est annoncé à l'ISBN lookup | end-to-end | `web/test/e2e/isbn-lookup.spec.js` | lookup ; `role=alert` contient « Open Library could not be reached. Try again in a moment. » ; bouton « Fill in the details manually » visible | `openLibraryUnreachable()` |
| idem — le délai d'attente (critère 5) | back integration | `server/src/test/java/net/booksnap/domain/openlibrary/api/IsbnLookupTest.java` | `GET /api/v1/isbn-lookup/{isbn}` → 502, réponse en moins de 3 s | `stub.respondAfter(Duration.ofSeconds(5))`, délai configuré 500 ms |
| un livre qu'Open Library connaît sans couverture est enregistré sans couverture | end-to-end | `web/test/e2e/isbn-lookup.spec.js` | lookup → `p.no-cover` ; « Submit » → « Book successfully created! » sans `p.cover-warning` ; `storedCover(page, isbn)` est `null` | `openLibraryKnows(isbn, { …, cover: null })` |
| un fichier choisi après l'ISBN lookup remplace la couverture Open Library | end-to-end | `web/test/e2e/isbn-lookup.spec.js` | lookup → `input#cover-upload` ← `fixtures/upload-cover.jpg` → « Submit » ; `storedCover(page, isbn)` égal aux octets du fichier | `openLibraryKnows(isbn, { …, cover: 'a' })` ; instance normale (`:5180`, mode démo désactivé) |
| un ISBN corrigé après l'ISBN lookup reçoit la couverture Open Library de son propre ISBN | end-to-end | `web/test/e2e/isbn-lookup.spec.js` | lookup de `isbnA` → `#isbn` remplacé par `isbnB` → « Submit » ; `storedCover(page, isbnB)` égal à `openLibraryCover('b')`, `storedCover(page, isbnA)` est `null` | `openLibraryKnows(isbnA, { …, cover: 'a' })`, `openLibraryKnows(isbnB, { …, cover: 'b' })` |
| un ISBN corrigé vers un ISBN sans couverture Open Library donne un livre sans couverture | end-to-end | `web/test/e2e/isbn-lookup.spec.js` | idem ; « Book successfully created! » ; `storedCover` `null` pour les deux | `isbnA` avec `cover: 'a'`, `isbnB` connu avec `cover: null` |
| un ISBN corrigé à la modification d'un livre est enregistré | end-to-end | `web/test/e2e/edit-book.spec.js` (nouveau) | catalogue → `searchCatalogFor` → menu de la ligne (`bookRow`) → « Update book » → `#isbn` (affiche l'ISBN-10) remplacé par `isbnB` → « Update Book » ; `GET /api/v1/books/{bookId}` par `page.request` : `isbn13 == isbnB`, `isbn10` `null` (l'ancien ISBN-10 et l'ancien ISBN-13 ont disparu) ; rouvrir « Update book » → `#isbn` vaut `isbnB` | `signIn(page, ACCOUNTS.librarian)` ; livre créé par `POST /api/v1/books` (en-tête `X-XSRF-TOKEN` de `csrfToken(page)`) avec titre unique, `isbn10` = 10 chiffres aléatoires, `isbn13` = `uniqueIsbn13()`, `isFiction: true`, `libraryId: 1`, `sectionName: 'Fiction'`, un auteur ; `isbnB = uniqueIsbn13()` |
| idem — l'autre ISBN est gardé si l'ISBN saisi est inchangé (critère « l'ISBN saisi est celui qui est enregistré ») | end-to-end | `web/test/e2e/edit-book.spec.js` | même livre (ISBN-10 et ISBN-13) → « Update book » → seul `#title` change (titre unique) → « Update Book » ; `GET /api/v1/books/{bookId}` : `isbn10` et `isbn13` inchangés | idem |
| un livre saisi à la main ne reçoit pas la couverture Open Library de son ISBN | end-to-end | `web/test/e2e/isbn-lookup.spec.js` | `/add` → « Fill Form » → saisie (titre, auteur, ISBN, Fiction, bibliothèque, section) → « Submit » ; « Book successfully created! » ; `storedCover(page, isbn)` est `null` | `openLibraryKnows(isbn, { …, cover: 'a' })` |
| une couverture Open Library impossible à enregistrer laisse le livre créé, avec un avertissement | end-to-end | `web/test/e2e/isbn-lookup.spec.js` | lookup → « Submit » ; « Book successfully created! » et `p.cover-warning` « The book was created, but its cover could not be saved. » ; `storedCover(page, isbn)` est `null` | `openLibraryKnows(isbn, { …, cover: 'oversized' })` |
| un élève ne peut pas faire d'ISBN lookup | back integration | `server/src/test/java/net/booksnap/domain/openlibrary/api/IsbnLookupTest.java` | `GET /api/v1/isbn-lookup/9780140328721` en `USER` → 403 ; `stub.requestCount() == 0` | `stub.knows("9780140328721", …)` |

Tests backend du contrat, rattachés aux critères (nommés en anglais, sans préfixe de
scénario sauf s'ils en prouvent un) :

| Ce qui est prouvé | Fichier | Pilote | Mise en place |
|---|---|---|---|
| lookup connu : 200, `title`, `authors`, `publishDate`, `publisher`, `isbn10`, `isbn13`, `numberOfPages`, `coverPreview` commence par `data:image/jpeg;base64,` et décode les octets du stub | `IsbnLookupTest.java` | `GET /api/v1/isbn-lookup/{isbn}` en `LIBRARIAN` | `stub.knows(isbn, title, jpeg)` |
| lookup connu sans couverture : `coverPreview` `null` | idem | idem | `stub.knows(isbn, title, null)` |
| ISBN inconnu : 404 | idem | idem | `stub.reset()` |
| Open Library injoignable : 502 | idem | idem | `stub.unreachable()` |
| ISBN mal formé (`abc`) : 400, `stub.requestCount() == 0` | idem | idem | — |
| import : 201, la ligne `cover` de l'ISBN contient les octets du stub ; remplace une couverture existante | `server/src/test/java/net/booksnap/domain/cover/api/OpenLibraryCoverImportTest.java` | `POST /api/v1/covers/open-library?isbn={isbn}` en `LIBRARIAN`, `csrf()` | `stub.knows(isbn, title, jpeg)` ; une couverture préexistante insérée en SQL pour le remplacement |
| import sans couverture chez Open Library, ou ISBN inconnu : 204, aucune ligne `cover` | idem | idem | `stub.knows(isbn, title, null)` / `stub.reset()` |
| import d'une image de plus de 2 Mo : 400, aucune ligne `cover` | idem | idem | `stub.knows(isbn, title, new byte[2_097_153])` |
| import, Open Library injoignable : 502 | idem | idem | `stub.unreachable()` |
| import sans `isbn` : 400, `stub.requestCount() == 0` | idem | `POST /api/v1/covers/open-library` | — |

### Tests existants que cette story change

| Test | Affirme aujourd'hui | Remplacé par |
|---|---|---|
| `web/test/e2e/catalog-polish.spec.js` — « an ISBN unknown to Open Library offers to fill in the form by hand » | même comportement, Open Library simulé dans le navigateur par `page.route('https://openlibrary.org/api/books*', …)` | « un ISBN inconnu d'Open Library propose de remplir le formulaire à la main » : simulé par le faux Open Library (`resetOpenLibrary()`), `page.route` supprimé, titre `feat-12: an ISBN unknown to Open Library offers to fill in the form by hand` |
| `server/src/test/java/net/booksnap/config/ApiAuthorizationMatrixTest.java` — `permissionMatrix` | 53 endpoints | deux lignes de plus : `GET /api/v1/isbn-lookup/` + `ABSENT_ISBN`, `STAFF` ; `POST /api/v1/covers/open-library`, `STAFF` ; le compte du Javadoc passe à 55 |

### Non automatisé

Aucun.

---

## Étapes

### 1. Configuration d'Open Library, et les tests loin du vrai

- `server/src/main/java/net/booksnap/domain/openlibrary/OpenLibraryProperties.java` :
  `@ConfigurationProperties("booksnap.open-library") record OpenLibraryProperties(URI url, Duration timeout)`.
- `server/src/main/resources/application.properties`, nouvelle section :

  ```properties
  booksnap.open-library.url=${BOOKSNAP_OPEN_LIBRARY_URL:https://openlibrary.org}
  booksnap.open-library.timeout=5s
  ```

  Commentaire court : délai de connexion et de lecture, par requête ; au-delà, Open Library
  est traité comme injoignable. 5 s est la valeur retenue pour la décision « assumée » de la
  spec.
- `server/src/test/resources/config/application.properties` (nouveau, le dossier
  `src/test/resources` n'existe pas encore) :
  `booksnap.open-library.url=http://127.0.0.1:9` et `booksnap.open-library.timeout=1s`.
  Spring Boot charge `classpath:/config/application.properties` **en plus** de
  `classpath:/application.properties` et par-dessus ; un `application.properties` à la racine
  des ressources de test **remplacerait** celui du main et ferait perdre toute la
  configuration. C'est ce fichier qui garantit que `ApiAuthorizationMatrixTest` et tout test
  futur ne contactent jamais openlibrary.org. `spring-boot:run` ne voit pas les ressources de
  test.

### 2. Le client Open Library et ses deux échecs

- `server/src/main/java/net/booksnap/domain/openlibrary/service/OpenLibraryClient.java`
  (`@Component`) :
  - `Optional<OpenLibraryEdition> findByIsbn(String isbn)` — `GET {url}/api/books?bibkeys=ISBN:{isbn}&jscmd=data&format=json`,
    premier élément de la réponse (objet vide → `Optional.empty()`).
  - `Optional<CoverImage> fetchCover(URI coverUrl)` — télécharge l'image, `record CoverImage(byte[] bytes, String contentType)`.
  - `OpenLibraryEdition` : records Jackson pour `title`, `authors[].name`, `publish_date`,
    `publishers[].name`, `identifiers.isbn_10` / `isbn_13`, `number_of_pages`,
    `cover.medium`. La couverture est l'URL `cover.medium` de la fiche — la même image
    qu'affichait l'aperçu d'aujourd'hui ; pas de `covers.openlibrary.org/b/isbn/…`, limité
    en débit par adresse IP.
  - Construit sur le `RestClient.Builder` injecté, avec
    `JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NORMAL).build())`
    et `setReadTimeout(timeout)`. **Les redirections** : `covers.openlibrary.org/b/id/…`
    redirige vers archive.org, et le `HttpClient` du JDK ne suit **aucune** redirection par
    défaut — sans `NORMAL`, toute couverture réelle échoue alors que les tests (stub sans
    redirection) passent.
  - Lecture bornée de l'image : `exchange(...)` et `readNBytes(maxSizeBytes + 1)`
    (`booksnap.cover.max-size-bytes`), pour ne jamais charger en mémoire une image sans
    limite. Au-delà de la limite, rendre ce qui a été lu : c'est `uploadCoverImage` qui
    refuse.
  - Toute `RestClientException` (connexion refusée, coupée, délai, statut 5xx) →
    `OpenLibraryUnavailableException`. Un 404 sur l'image → `Optional.empty()`.
  - En-tête `User-Agent: BookSnap` (générique).
- `server/src/main/java/net/booksnap/exception/openlibrary/OpenLibraryUnavailableException.java`
  et `IsbnNotFoundOnOpenLibraryException.java` ; handlers dans `GlobalExceptionHandler` :
  **502** « Open Library could not be reached » (journalisé en `warn` avec la cause, comme
  le reste du fichier : sans renvoyer le message d'origine) et **404**.

### 3. L'ISBN lookup : `GET /api/v1/isbn-lookup/{isbn}`

- `server/src/main/java/net/booksnap/domain/openlibrary/api/IsbnLookupController.java`,
  `@RequestMapping("api/v1/isbn-lookup")`, `@GetMapping("/{isbn}")` →
  `IsbnLookupResponse`.
- `server/src/main/java/net/booksnap/domain/openlibrary/api/dto/IsbnLookupResponse.java` :
  `record IsbnLookupResponse(String title, List<String> authors, String publishDate, String publisher, String isbn10, String isbn13, Integer numberOfPages, String coverPreview)`.
  `publishDate` est la chaîne d'Open Library telle quelle (le formulaire la met dans un
  champ numérique, comme aujourd'hui) ; `coverPreview` = `data:<type>;base64,<octets>`, ou
  `null` si la fiche n'a pas de `cover.medium`, si l'image est introuvable, dépasse
  `booksnap.cover.max-size-bytes` **ou si son téléchargement échoue** — la fiche est rendue
  quand même : seul l'échec de la fiche donne 502.
- `server/src/main/java/net/booksnap/domain/openlibrary/service/IsbnLookupService.java`
  (classe, pas d'interface nécessaire — mais suivre `XService`/`XServiceImpl` si le build
  préfère l'uniformité) : `IsbnLookupResponse lookUp(String isbn)`.
- Validation de l'ISBN **dans le code**, pas par `@Pattern` sur le `@PathVariable` :
  `\d{13}|\d{9}[\dX]`, sinon `BadRequestException` (400) **avant** tout appel. Une
  contrainte Bean Validation sur un paramètre donne `ConstraintViolationException`, qu'aucun
  handler ne traite : 500.
- `SecurityConfig.authorize`, nouveau groupe après « Books » :
  `.requestMatchers(HttpMethod.GET, "/api/v1/isbn-lookup/*").hasAnyRole(LIBRARIAN, ADMIN)`.
  Un chemin sous `/api/v1/books/…` aurait été pris par `GET /api/v1/books/*`
  (`authenticated()`, donc ouvert aux élèves) selon l'ordre des règles.

### 4. L'import de la couverture : `POST /api/v1/covers/open-library?isbn=`

- `CoverController.importOpenLibraryCover(@RequestParam(defaultValue = "") String isbn)` →
  `ResponseEntity<Void>` : 201 si une couverture a été enregistrée, 204 si Open Library ne
  connaît pas l'ISBN ou n'a pas de couverture. `defaultValue` : un `@RequestParam` requis
  absent répond 500 (CLAUDE.md) ; l'ISBN vide ou mal formé → 400 par la même validation
  qu'à l'étape 3 (la mettre dans une petite classe partagée, p. ex.
  `net.booksnap.domain.openlibrary.Isbn.requireWellFormed`).
- Le service : `OpenLibraryCoverImporter` (ou une méthode de `IsbnLookupService`) dans
  `domain/openlibrary/service` — `boolean importCover(String isbn)` : `findByIsbn`, puis
  `fetchCover(cover.medium)`, puis `coverService.uploadCoverImage(bytes, contentType, isbn)`.
  La taille et le type sont vérifiés par `uploadCoverImage` (400) : une seule règle pour les
  deux sources, critère « 2 Mo vaut aussi pour Open Library ». `uploadCoverImage` remplace
  une couverture existante (décision « confirmé » de la spec).
- Ne pas rendre l'import `@Transactional` : l'appel réseau ne doit pas tenir une connexion à
  la base pendant le délai d'attente ; seule l'écriture (`uploadCoverImage`) est
  transactionnelle.
- `SecurityConfig.authorize`, groupe « Covers » :
  `.requestMatchers(HttpMethod.POST, "/api/v1/covers/open-library").hasAnyRole(LIBRARIAN, ADMIN)`.
- Le Javadoc de `CoverController` / le commentaire de `uploadCoverImage` ne parle pas
  d'Open Library : rien à retirer. Pour US-04, voir « Choix de conception ».

### 5. Bruno

- `server/API/IsbnLookupController/folder.bru` (`seq: 14`, docs : `GET /isbn-lookup/{isbn}`
  librarian, admin ; 404 ISBN inconnu, 502 Open Library injoignable ou trop lent) et
  `lookUpIsbn.bru` (ISBN d'exemple `9780140328721`).
- `server/API/CoverController/importOpenLibraryCover.bru` (`X-XSRF-TOKEN`, 201/204/400/502) ;
  `folder.bru` liste la nouvelle route ; `uploadCover.bru` précise qu'il ne reçoit que des
  fichiers choisis par l'utilisateur (la couverture Open Library passe par
  `importOpenLibraryCover`).

### 6. Le front passe par le serveur

Une seule étape : `BookService.createBook` et ses appelants changent ensemble.

- `web/src/api/api-routes.js` : `ISBN_LOOKUP: '/api/v1/isbn-lookup'`.
- `web/src/api/isbnLookup.js` (nouveau) : `lookUpIsbn(isbn)` par `apiFetch` ; 404 → `Error`
  avec `notFound = true` ; autre statut non `ok` → `Error` avec `status`. Supprimer
  `web/src/api/openLibrary.js`.
- `web/src/api/cover.js` : `uploadCover(coverFile, isbn)` n'accepte plus qu'un `Blob` (la
  branche `typeof coverSource === 'string'` et son `fetch` disparaissent) ; nouvelle
  `importOpenLibraryCover(isbn)` → `POST ${API_ROUTES.COVERS}/open-library?isbn=…`, lève
  une `Error` (avec `status`) si la réponse n'est pas `ok` ; 201 comme 204 sont un succès.
- `web/src/utils/bookMapper.js` : `fromIsbnLookup(result)` → le format du formulaire
  (`title`, `authors: [{ name }]`, `publish_date`, `publishers: [publisher]` ou `[]`,
  `identifiers: { isbn_10: [...]|[], isbn_13: [...]|[] }`, `number_of_pages`,
  `cover: coverPreview ? { medium: coverPreview } : null`) **plus `fromIsbnLookup: true`**.
  `toFormFormat` ne change pas : la modification garde son chemin.
- `BookService.fetchByIsbn(isbn)` : `fromIsbnLookup(await lookUpIsbn(isbn))` ; l'erreur
  `notFound` remonte telle quelle, `add-book-view._fetchBookByIsbn` ne change pas.
- `book-form-bks._handleSubmit` : `cover` devient le **fichier choisi seulement**
  (`coverUpload.hasNewCover() ? coverUpload.getCover() : null`) — `getCover()` rend sinon
  la data URL de l'aperçu ; ajouter au détail de `book-submit`
  `coverFromOpenLibrary: Boolean(this.book?.fromIsbnLookup) && !coverChanged`. La
  modification lit `cover` et `coverChanged` comme avant : inchangée.
- `BookService.createBook(formData, { coverFile = null, coverFromOpenLibrary = false } = {})` :
  après un 201, `coverFile` → `uploadCover` (comme aujourd'hui, y compris le message « A book
  needs an ISBN… ») ; sinon `coverFromOpenLibrary` et un ISBN principal →
  `importOpenLibraryCover(primaryIsbn)` ; un échec de l'un ou l'autre pose
  `response.coverError`. L'ISBN principal est celui que le livre reçoit (`getPrimaryIsbn`
  sur les données du formulaire), donc l'ISBN corrigé une fois l'étape 7 faite.
- `create-book-bks.submitBook(bookData, { coverFile, coverFromOpenLibrary })` ; appelants :
  `add-book-view._handleBookSubmit` (lit `cover`, `coverFromOpenLibrary` du détail) et
  `catalog-view._handleCreateSubmit` (saisie à la main : `coverFromOpenLibrary` vaut `false`
  puisque le formulaire n'a pas de `book`).
- `cover-upload-bks.js:10` : le commentaire « OpenLibrary or external cover URL » devient
  juste (image URL : object URL ou data URL).
- Vérifier : `grep -rn "openlibrary" web/src` ne rend rien (critère 1).

« Une couverture introuvable n'est pas une erreur » : l'import répond 204, `apiFetch` le voit
`ok`, pas de `coverError`, pas d'avertissement.

### 7. L'ISBN saisi est celui qui est enregistré, à l'ajout comme à la modification

Dans `book-form-bks._handleSubmit`, ne recopier `this.book.identifiers.isbn_10` /
`isbn_13` dans `bookData` que si l'ISBN saisi (`bookData.isbn`) est l'un d'eux ; sinon, seul
l'ISBN saisi part (`mapBookFormData` le range en `isbn10` ou `isbn13` selon sa longueur, et
met l'autre à `null`). La règle vaut pour les deux modes : pas de condition sur `this.mode`.
`formDataMapper.js` ne change pas (ses commentaires « e.g., from OpenLibrary » restent vrais :
les deux ISBN ne sont pré-remplis que si l'ISBN saisi est inchangé).

- En modification, `toFormFormat` donne `isbn_10: []` quand le livre n'a pas d'ISBN-10 : la
  comparaison doit porter sur les valeurs (`identifiers.isbn_10?.[0]`), pas sur la présence
  du tableau.
- Côté serveur rien ne change : `BookServiceImpl.updateBook` écrit `isbn10` / `isbn13` tels
  que reçus (`null` compris) puis `followCover(previousIsbn, primaryIsbn(book))`.
  `catalog-view._handleUpdateSubmit` compare déjà `_updateOriginalIsbn` à `result.isbn` pour
  vider le cache des couvertures : il voit maintenant un vrai changement.
- Sans cette étape, les scénarios « un ISBN corrigé… » échouent : le livre est enregistré
  sous l'ancien ISBN.

### 8. Le harnais de bout en bout simule Open Library

- `web/test/e2e/support/harness.js` : `OPEN_LIBRARY_STUB_PORT = 8190`.
- `web/test/e2e/support/open-library-stub.js` : serveur `node:http` autonome (lancé par
  `node test/e2e/support/open-library-stub.js`, port en variable d'environnement), état en
  mémoire :
  - `GET /api/books?bibkeys=ISBN:<isbn>&…` → `{ "ISBN:<isbn>": { title, authors: [{name}], number_of_pages, identifiers: { isbn_13: [isbn] }, cover: { medium: "http://127.0.0.1:<port>/covers/<isbn>.jpg" } } }`
    (sans `cover` si `null`), ou `{}` ;
  - `GET /covers/<isbn>.jpg` → l'image (`a`, `b` lues depuis `web/test/e2e/fixtures/`, ou un
    tampon de 2 Mo + 1 octet en `image/jpeg` pour `oversized`) ;
  - mode injoignable : `req.socket.destroy()` sur les deux routes ;
  - contrôle : `POST /__stub/reset`, `PUT /__stub/isbn/<isbn>`, `POST /__stub/unreachable`,
    `GET /__stub/health`.
- `web/test/e2e/support/open-library.js` : les fonctions de la test map, qui appellent le
  contrôle par `fetch` depuis Node.
- `web/test/e2e/fixtures/cover-a.jpg`, `cover-b.jpg`, `upload-cover.jpg` : trois petits JPEG
  distincts (p. ex. `ffmpeg -f lavfi -i color=c=red:s=60x90 -frames:v 1 cover-a.jpg`).
- `web/playwright.config.js` : le faux Open Library en **premier** `webServer`
  (`url: http://127.0.0.1:8190/__stub/health`) ; les deux backends reçoivent
  `--booksnap.open-library.url=http://127.0.0.1:8190` dans `BOOKSNAP_E2E_BACKEND_ARGS`
  (celui de la démo garde `--booksnap.demo.enabled=true`). Critère 4.
- `.claude/CLAUDE.md`, section « End-to-end » : une phrase — le harnais démarre aussi un faux
  Open Library sur `:8190`, interrogé par les deux backends ; un test le programme par
  `support/open-library.js`, jamais par `page.route`.

### 9. ADR

`docs/adr/0013-le-navigateur-ne-contacte-plus-open-library.md`, en français, au format de
`0012` : le serveur fait l'ISBN lookup, fournit l'aperçu et enregistre lui-même la couverture
Open Library, pour savoir d'où vient une couverture ; rejetés : le `<img>` vers
covers.openlibrary.org (deux appels pour une image, front en contact avec Open Library) et le
renvoi des octets par le navigateur (origine inconnaissable, US-04 impossible). Conséquence :
`POST /api/v1/covers` ne reçoit plus que des fichiers choisis.

### 10. Vérifications

`cd server && ./mvnw -q test` ; `npm run lint` dans `web/` ;
`npm run test:e2e -- test/e2e/isbn-lookup.spec.js test/e2e/catalog-polish.spec.js` dans `web/`.
Démarrer le backend une fois (`ddl-auto=validate` : aucune migration dans cette story).

---

## Trace des critères d'acceptation

| Critère de la spec | Étape |
|---|---|
| Aucune URL d'Open Library dans le front | 6 |
| Adresse d'Open Library configurable, tests sur simulation | 1, 8 (et le stub backend de la test map) |
| Test existant de `catalog-polish.spec.js` simulé côté serveur | 8 (réécrit par le test-writer) |
| Les deux instances du harnais utilisent la simulation | 8 |
| Délai d'attente ; dépassement = « could not be reached » | 1, 2 |
| Nouveaux endpoints réservés au personnel, `.bru` | 3, 4, 5 |
| `POST /api/v1/covers` ne reçoit plus que des fichiers choisis | 6 |
| ADR | 9 |
| La modification affiche et enregistre sa couverture comme avant | 6 (le chemin `updateBook` ne change pas pour la couverture) |
| L'ISBN saisi est celui qui est enregistré, à l'ajout comme à la modification ; l'autre ISBN gardé seulement s'il est inchangé | 7 |
| Critères permanents | 5, 10 ; aucune migration |

---

## Où ça risque de casser

- **Étape 1** — si le fichier de test est mis à la racine (`src/test/resources/application.properties`),
  tous les tests échouent au démarrage (plus de datasource) : c'est l'emplacement `config/`
  qui fait l'ajout. Si on l'oublie, `ApiAuthorizationMatrixTest` interroge le vrai
  openlibrary.org pour `9999999999999`, et passe ou échoue selon le réseau.
- **Étape 2** — en vérification manuelle avec le vrai Open Library, « No cover available »
  alors que la fiche a une couverture : redirections non suivies. Les tests ne le voient
  pas.
- **Étape 3** — un ISBN mal formé qui répond 500 : la validation a été posée en annotation.
- **Étape 6** — « The book was created, but its cover could not be saved. » à chaque ajout
  par ISBN : `cover` porte encore la data URL et part dans `uploadCover`, ou 204 est traité
  comme une erreur. Un livre ajouté par « Fill Form » qui reçoit une couverture : le
  drapeau `fromIsbnLookup` survit à `_switchTab('form')` (la vue garde `this.book`, mais
  `book-form-bks.reset()` remet `book` à `null` dans le formulaire ; vérifier que le
  formulaire rendu sous l'onglet Fill Form n'a pas reçu le livre de la recherche).
- **Étape 8** — tous les tests de bout en bout échouent au démarrage si le faux Open Library
  ne répond pas sur `/__stub/health` ; un test qui crée deux fois le même titre ou le même
  ISBN finit sur « Book already in store » au lieu de « Book successfully created! ».
- **Scénarios « ISBN corrigé »** — sans l'étape 7, la couverture est enregistrée sous
  l'ISBN de la recherche, et `storedCover(page, isbnB)` est `null`. En modification, une
  comparaison sur la présence de `identifiers.isbn_10` (tableau vide, donc vrai) au lieu de
  sa valeur garde l'ancien comportement pour les livres sans ISBN-10.

---

## Problèmes trouvés dans la spec

1. **Résolu (spec amendée le 16/12/2026)** — un ISBN corrigé dans le formulaire était
   ignoré, à l'ajout comme à la modification. La spec décide maintenant que l'ISBN saisi est
   celui qui est enregistré, dans les deux modes, avec un scénario et un critère de plus :
   étape 7, test map (`edit-book.spec.js`), trace.
2. Mineur, sans effet sur les tests : le scénario 1 dit que le formulaire affiche
   « l'ISBN 9780140328721 ». Le formulaire affiche l'ISBN-10 quand Open Library en donne un,
   ce que fait le vrai Open Library pour ce livre (`0140328726`) ; la simulation n'expose que
   l'ISBN-13. La vérification manuelle (étape 2) ne cite pas l'ISBN : rien ne s'y contredit.
