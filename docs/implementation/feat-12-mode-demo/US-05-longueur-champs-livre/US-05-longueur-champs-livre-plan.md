# US-05 — Plan d'implémentation

[← Spec](US-05-longueur-champs-livre-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin à travers le
> code tel qu'il était le 17/12/2026 et pourra être supprimé une fois la story livrée.
> Il remplace le plan écrit avant l'amendement de la spec (ISBN de couverture, bouton
> « Update Book », types Flyway des colonnes).

## État des lieux

- **Les quatre requêtes JSON sont déjà validées** : `BookController.addNewBook` /
  `updateBook` et `CopyController.createCopy` / `updateCopy` prennent leur corps en
  `@RequestBody @Valid`. Une annotation posée sur un composant de record s'applique sans
  toucher aux contrôleurs, et un refus arrive à
  `GlobalExceptionHandler.handleValidationExceptions` (400, `ApiError`, messages des
  `FieldError` joints par `"; "`).
- **Ce qui existe sur ces champs** : `CreateBookRequest.title` et `UpdateBookRequest.title`
  portent `@NotNull` ; `CreateBookRequest.sectionName` et `CreateCopyRequest.sectionName`
  portent `@NotNull` ; `publisher`, `authors`, `genres` (`Set<String>`) et
  `UpdateCopyRequest.sectionName` ne portent rien. `Size` est déjà importé dans les deux
  requêtes de livre (ISBN) ; `UpdateCopyRequest` n'importe rien de `jakarta.validation`.
- **Le modèle à suivre** : `AccountFieldRules` (`domain/user/api/dto`) — classe `final` de
  constantes de messages, importées en `static` par les requêtes de compte
  (`@Size(max = 255, message = NAME_TOO_LONG)`).
- **Types des colonnes, vérifiés sur `booksnap_db` le 17/12/2026 (après sa
  reconstruction)** : `book.title` et `book.publisher` `text`, `author.name` et
  `genre.name` `citext` sans limite, `copy.section_name` `varchar(255)`, `cover.isbn`
  `varchar(13)`. Les covers existantes ont toutes un ISBN de 13 caractères ; les livres,
  13 (`isbn13`) et 10 (`isbn10`). Conforme à la spec.
- **Le code d'identification d'une copie** (`QRCodeService.generateIdentificationCode`)
  ne garde que trois lettres de la section : une section de 255 caractères ne déborde pas
  `copy.identification_code varchar(255)`.
- **Couverture** : `CoverController.uploadCoverImage` (`POST /api/v1/covers?isbn=`,
  `@RequestParam String isbn`) refuse d'abord en mode démo (423), puis appelle
  `CoverServiceImpl.uploadCoverImage`, qui refuse un ISBN nul ou blanc
  (`BadRequestException("ISBN is required to upload a cover")` → `handleBadRequest`, 400
  au format `ApiError`) et ne regarde pas sa longueur : 14 caractères atteignent
  `coverRepository.save` et donnent un 500 sur `varchar(13)`. Le même
  `uploadCoverImage` sert à `OpenLibraryCoverImporter.importCover`, qui a déjà passé
  `Isbn.requireWellFormed` (10 ou 13 chiffres) : une règle de longueur dans le service ne
  change rien sur ce chemin. `Isbn.requireWellFormed` n'est **pas** réutilisé : la spec
  fixe une règle de longueur (« 10 ou 13 caractères », comme `CreateBookRequest`) et un
  autre message (« ISBN must be 10 or 13 characters long. »), là où lui exige des
  chiffres (« ISBN must be 10 or 13 digits »).
- **Bruno** : `server/API/CoverController/uploadCover.bru` documente les 400 de l'envoi
  (corps vide, trop gros, type non image) : il doit citer le nouveau refus (critère 6).
  Aucun `.bru` de `BookController/` ni `CopyController/` ne documente d'erreur de
  validation.
- **Front, formulaire du livre** (`web/src/features/book/book-form-bks/book-form-bks.js`) :
  `#title` et `#publisher` ont `pattern=${TEXT_FIELD_PATTERN}` (`{1,255}` : un texte
  trop long rend le formulaire invalide, mais n'est pas coupé) ; `#sectionName`,
  `#authors` et `#genres` ont un `pattern` en `{1,500}` : un auteur ou un genre de 300
  lettres passe le formulaire et atteint le serveur, ce que veulent les scénarios. Aucun
  champ n'a `maxlength` hors `#isbn`.
- **« Update Book »** lit `_isFormValid()` au rendu. Seuls `#title`, `#authors`, `#isbn`,
  `#sectionName` (`@input` → `requestUpdate()`), `#libraryId` et `#type` (`@change`)
  provoquent un nouveau rendu ; une saisie dans `#publisher` ou `#genres` seule laisse le
  bouton désactivé (décision de la spec : à corriger).
- **Copies** : `new-copy-modal-bks` (`#new-copy-section`) et `copy-section-modal-bks`
  (`#new-section-name`) affichent déjà `err.message` ; `createCopy` et `updateCopy`
  (`web/src/api/copy.js`) jettent déjà le `message` du corps. Seul `maxlength` leur manque.
- **Ajout d'un livre** : `create-book-bks.submitBook` affiche le `message` du corps de
  toute réponse ni 201 ni 409 dans `.modal-error p.error-message`. Rien à changer.
- **Modification d'un livre** : `updateBook` (`web/src/api/book.js`) jette
  `HTTP error! status: 400`, que son propre `catch` ré-enveloppe en
  `Failed to update book: Error: …` — corps jamais lu, statut perdu. Seul appelant :
  `BookService.updateBook` (`web/src/api/bookService.js`), qui n'attrape rien, appelé
  seulement par `catalog-view._handleUpdateSubmit`, qui affiche « The book could not be
  saved. Please try again. » quoi qu'il arrive. `deleteBook`, dans le même fichier, a la
  forme attendue (`errorData.message`, `error.status`).
- **Playwright respecte `maxlength`** (`NOTES.md`) : `fill()` d'un texte de 300 caractères
  laisse 255 caractères.

---

## Choix de conception

Aucun. Les messages vont dans une classe de constantes sur le modèle
d'`AccountFieldRules` ; le refus de l'ISBN de couverture rejoint le refus de l'ISBN vide
dans `CoverServiceImpl` ; `updateBook` prend la forme de `deleteBook` ; le correctif du
bouton reprend le `@input` → `requestUpdate()` des autres champs. Tout suit un motif
existant et se défait sans coût.

---

## Test map

Les scénarios « par l'API » se prouvent au niveau back integration ; ceux qui parlent
d'un champ ou d'une modale, au bout en bout. Le nom de chaque test commence par
`feat-12: ` suivi du titre du scénario en anglais (ex. `feat-12: a book title over 255
characters is refused with its message`).

Règles communes aux tests back de cette story :

- `@SpringBootTest` + `@AutoConfigureMockMvc` + `@Transactional` (rollback :
  `lifecycle_event` est en ajout seul et la base est celle du développement), comme
  `server/src/test/java/net/booksnap/domain/book/api/BookAndCopyDeletionTest.java`.
- Requêtes `.with(user("librarian@example.com").roles("LIBRARIAN")).with(csrf())`.
- **Une seule valeur trop longue par requête** : `handleValidationExceptions` joint les
  messages de toutes les erreurs par `"; "`, dans un ordre non garanti, et répète le
  message pour chaque élément fautif d'un ensemble. Avec une seule valeur fautive,
  `$.message` est exactement le message attendu.
- Textes de longueur exacte faits de lettres, rendus uniques (la création refuse un
  titre déjà présent : 409 « Book already in store ») — par ex. un préfixe `UUID` sans
  tirets complété de `a` jusqu'à la longueur voulue.
- Bibliothèque : `SELECT id FROM library WHERE name = 'Preschool'`. Corps minimal de
  création : `{"title", "isFiction": true, "genres": [], "authors": ["<nom court unique>"],
  "libraryId", "sectionName": "Fiction"}`. La réponse de `POST /api/v1/books` contient
  `bookId` et `copyId`. Corps de modification (`UpdateBookRequest`) : `title`,
  `isFiction`, `authors`, `genres`, `publisher`… (les champs absents sont `null`).
- Après une requête refusée, appeler `entityManager.flush()` n'est pas nécessaire (rien
  n'a été écrit) ; après une requête acceptée, flusher avant de lire en SQL.

| Scénario | Niveau | Fichier de test | Pilote | Mise en place |
|---|---|---|---|---|
| un titre de livre de plus de 255 caractères est refusé avec son message | back integration | `server/src/test/java/net/booksnap/domain/book/api/BookAndCopyTextLimitsTest.java` (nouveau) | `POST /api/v1/books` avec `title` de 256 caractères ; `PUT /api/v1/books/{bookId}` avec `title` de 256 caractères. Attendu, pour chacun : 400, `$.message` égal à `Title must be at most 255 characters.` ; à la création, aucune ligne `book` de ce titre (`SELECT count(*) FROM book WHERE title = ?`) ; à la modification, `book.title` inchangé | règles communes ; le livre à modifier est créé dans le test par `POST /api/v1/books` avec un titre court unique |
| un titre de livre de 255 caractères est accepté en entier | back integration | même fichier | `POST /api/v1/books` avec `title` de 255 caractères exactement. Attendu : 201, et `book.title` en base (via `bookId` de la réponse) égal au titre entier | règles communes |
| un éditeur de plus de 255 caractères est refusé avec son message | back integration | même fichier | `POST /api/v1/books` et `PUT /api/v1/books/{bookId}`, chacun avec `publisher` de 256 caractères (titre court valide). Attendu : 400, `$.message` égal à `Publisher must be at most 255 characters.` | règles communes ; livre à modifier créé dans le test |
| une section de plus de 255 caractères est refusée avec son message | back integration | même fichier | `POST /api/v1/books` (`sectionName` de 256) ; `POST /api/v1/copies` (`{"bookId", "libraryId", "sectionName": <256>, "status": "available"}`) ; `PUT /api/v1/copies/{copyId}` (`{"sectionName": <256>}`). Attendu, pour chacun : 400, `$.message` égal à `Section name must be at most 255 characters.` ; pour la création de copie, le nombre de lignes `copy` du livre inchangé (`SELECT count(*) FROM copy WHERE book_id = ?`) ; pour la modification, `copy.section_name` inchangé | règles communes ; livre et première copie créés dans le test par `POST /api/v1/books` (`bookId`, `copyId` dans la réponse) |
| un nom d'auteur de plus de 255 caractères est refusé avec son message | back integration | même fichier | `POST /api/v1/books` et `PUT /api/v1/books/{bookId}` avec `authors: ["<nom court>", "<256 caractères>"]`. Attendu : 400, `$.message` égal à `Author names must be at most 255 characters.` ; aucune ligne `author` de ce nom (`SELECT count(*) FROM author WHERE name = ?`) | règles communes ; un seul nom trop long par requête |
| un nom de genre de plus de 255 caractères est refusé avec son message | back integration | même fichier | idem avec `genres: ["<genre court>", "<256 caractères>"]`. Attendu : 400, `$.message` égal à `Genre names must be at most 255 characters.` ; aucune ligne `genre` de ce nom | règles communes |
| l'ISBN d'une couverture envoyée compte 10 ou 13 caractères | back integration | `server/src/test/java/net/booksnap/domain/cover/api/CoverApiTest.java` (existant) | `POST /api/v1/covers` avec `.param("isbn", "<14 chiffres>")`, `.contentType(MediaType.IMAGE_JPEG)`, `.content(OpenLibraryStub.jpeg())`. Attendu : 400 ; corps `ApiError` : `$.status` 400, `$.message` égal à `ISBN must be 10 or 13 characters long.`, `$.path` `/api/v1/covers` ; le nombre de lignes de `cover` inchangé (`SELECT count(*) FROM cover`, lu avant et après) | classe existante (mode démo désactivé par défaut, `@Transactional`, compte `librarian@example.com` rôle `LIBRARIAN`, `csrf()`), comme `acceptsACoverSentFromAFile` |
| le formulaire du livre coupe le titre, l'éditeur et la section à 255 caractères | end-to-end | `web/test/e2e/book-text-limits.spec.js` (nouveau) | `/add`, bouton « Fill Form » ; dans `book-form-bks` : `#title`, `#publisher`, `#sectionName` remplis par `fill` d'un texte de 300 lettres. Attendu : chaque valeur longue de 255 et égale aux 255 premiers caractères. `#sectionName` n'existe qu'à l'ajout (pas dans la modale « Update Book ») | `signIn(page, ACCOUNTS.librarian)` (`support/sign-in.js`, `support/accounts.js`) ; `bookForm(page)` (`support/book-forms.js`). Texte en lettres seules : les `pattern` refusent d'autres caractères, sans effet sur la coupe mais plus lisible |
| les champs de section d'une copie s'arrêtent à 255 caractères | end-to-end | même fichier | Catalogue : `searchCatalogFor(page, title)`, `expandBook(page, title)`, dans `copy-table-bks` le bouton « Add new copy » → `new-copy-modal-bks` `#new-copy-section` rempli de 300 lettres ; attendu : valeur de 255 caractères, les 255 premiers. Puis fermer la modale, `copyRow(page, code)` bouton « More actions » → menuitem « Update section » → `copy-section-modal-bks` `#new-section-name` rempli de 300 lettres ; même attendu | livre créé par `createBook(page, prefix)` (`support/lifecycle-fixtures.js` : rend `title`, `code` de la première copie), bibliothèque 1 ; `signIn` librarian |
| un auteur trop long saisi dans le formulaire affiche le message du serveur | end-to-end | même fichier | `/add`, « Fill Form » ; `#title` = `uniqueTitle(…)`, `#authors` = 300 lettres sans virgule, `#isbn` = `uniqueIsbn13()`, puis `fillCopyDetails(page)` et clic sur « Submit » (`exact: true`). Attendu : la modale de `create-book-bks` affiche `Author names must be at most 255 characters.` (`create-book-bks .modal-error .error-message`) | `signIn` librarian ; `bookForm`, `fillCopyDetails` (`support/book-forms.js`), `uniqueTitle` (`support/lifecycle-fixtures.js`), `uniqueIsbn13` (`support/open-library.js`). Le chemin n'appelle pas Open Library. `#authors` refuse les chiffres : lettres seules |
| à la modification d'un livre, un refus de validation affiche le message du serveur | end-to-end | `web/test/e2e/edit-book.spec.js` (existant, `describe('edit a book')`) | `openUpdateForm(page, title)` (`support/book-forms.js`, rend le dialogue « Update Book ») ; **seul** `dialog.locator('#genres')` est rempli, de 300 lettres ; clic sur le bouton « Update Book » du dialogue. Attendu : le bouton est actif, le dialogue reste ouvert et `error-message-bks.update-error` affiche `Genre names must be at most 255 characters.` | livre créé par `createBook(page, prefix)` (`support/lifecycle-fixtures.js`) ; `signIn` librarian. Ne saisir que le genre : c'est le scénario, et c'est ce qui prouve que le bouton s'active sur une saisie dans `#genres` |

### Tests existants que cette story change

Aucun. Aucun test n'affirme « The book could not be saved. Please try again. », ni
`HTTP error!` sur la modification d'un livre, ni l'acceptation d'un texte de plus de 255
caractères dans ces champs, ni l'acceptation d'un ISBN de couverture d'une autre longueur
que 10 ou 13 (`CoverApiTest` et `CoverApiDemoModeTest` utilisent `9780140328721`,
`ApiAuthorizationMatrixTest` appelle `POST /api/v1/covers` sans ISBN, cas inchangé ;
`covers.spec.js` utilise `uniqueIsbn13()`).

### Non automatisé

Aucun.

---

## Étapes

### 1. Les messages des textes d'un livre, dans une classe de constantes

Nouveau fichier `server/src/main/java/net/booksnap/domain/book/api/dto/BookFieldRules.java`,
sur le modèle d'`AccountFieldRules`, mais `public` (les requêtes de copie, dans
`domain/copy/api/dto`, s'en servent aussi) :

```java
public final class BookFieldRules {
    public static final int MAX_LENGTH = 255;
    public static final String TITLE_TOO_LONG = "Title must be at most 255 characters.";
    public static final String PUBLISHER_TOO_LONG = "Publisher must be at most 255 characters.";
    public static final String SECTION_NAME_TOO_LONG = "Section name must be at most 255 characters.";
    public static final String AUTHOR_NAME_TOO_LONG = "Author names must be at most 255 characters.";
    public static final String GENRE_NAME_TOO_LONG = "Genre names must be at most 255 characters.";
    private BookFieldRules() {}
}
```

Les messages sont ceux de la spec, point final compris.

### 2. Les annotations sur les quatre requêtes

- `CreateBookRequest` : `@Size(max = MAX_LENGTH, message = TITLE_TOO_LONG)` sur `title`
  (à côté du `@NotNull`), `PUBLISHER_TOO_LONG` sur `publisher`, `SECTION_NAME_TOO_LONG`
  sur `sectionName` ; et **sur les éléments** des ensembles :

  ```java
  Set<@Size(max = MAX_LENGTH, message = GENRE_NAME_TOO_LONG) String> genres,
  Set<@Size(max = MAX_LENGTH, message = AUTHOR_NAME_TOO_LONG) String> authors,
  ```

- `UpdateBookRequest` : les mêmes, sans section.
- `CreateCopyRequest.sectionName` et `UpdateCopyRequest.sectionName` :
  `@Size(max = MAX_LENGTH, message = SECTION_NAME_TOO_LONG)`. `@Size` laisse passer
  `null` : une modification de copie sans section (changement de statut ou de
  bibliothèque) n'est pas touchée.

Pas de `trim()` dans un constructeur compact, contrairement à `LibraryNameRequest` : la
spec compte la longueur sur la valeur reçue.

Piège (vigilance de la spec) : `@Size` posé sur `Set<String> authors` — et non sur
l'argument de type — compte le nombre d'auteurs. La forme ci-dessus produit un
`FieldError` par élément trop long (champ `authors[]`), dont `handleValidationExceptions`
lit le message par défaut.

`./mvnw -q test` à ce point : la suite passe, aucun test existant n'envoie de texte de
plus de 255 caractères.

### 3. L'ISBN d'une couverture envoyée compte 10 ou 13 caractères

`server/src/main/java/net/booksnap/domain/cover/service/CoverServiceImpl.java`,
`uploadCoverImage` : juste après le refus de l'ISBN nul ou blanc (qui reste tel quel, avec
son message), refuser toute longueur autre que 10 ou 13 par
`BadRequestException("ISBN must be 10 or 13 characters long.")`. `handleBadRequest`
répond déjà 400 au format `ApiError` (critère 2).

Dans le service et non dans `CoverController` : le refus de l'ISBN vide y est déjà, et
l'ordre du contrôleur est conservé — en mode démo, le 423 passe avant tout examen de
l'ISBN. Sur le chemin d'Open Library, `Isbn.requireWellFormed` a déjà refusé tout ISBN
qui ne compte pas 10 ou 13 chiffres : rien n'y change.

Pas d'annotation `@Size` sur le `@RequestParam` : `CoverController` est `@Validated`, et
une contrainte sur un paramètre lève `ConstraintViolationException`, qu'aucun handler ne
traite — 500 (`NOTES.md`).

### 4. Bruno : le nouveau refus dans `uploadCover.bru`

`server/API/CoverController/uploadCover.bru`, bloc `docs` : ajouter au paragraphe
« Returns 400 if … » le cas d'un ISBN qui ne compte pas 10 ou 13 caractères, avec son
message « ISBN must be 10 or 13 characters long. » (critère 6). Rien d'autre à changer.

### 5. `updateBook` laisse passer le message et le statut

`web/src/api/book.js`, `updateBook` : retirer le `try`/`catch` qui ré-enveloppe, et sur
une réponse non `ok` jeter comme `deleteBook` :

```js
const errorData = await response.json().catch(() => ({}));
const error = new Error(errorData.message || `Failed to update book: ${response.status}`);
error.status = response.status;
throw error;
```

Une erreur réseau (`fetch` qui rejette) remonte telle quelle. `BookService.updateBook`
n'attrape rien : rien à y changer.

`web/src/views/catalog-view/catalog-view.js`, `_handleUpdateSubmit` : dans le `catch`,
`this.updateError = err.status === 400 ? err.message : 'The book could not be saved. Please try again.'`.
Tout autre échec garde le message fixe (décision de la spec). Un 400 vient aussi de
`FictionBookHasDeweyCodeException`, `IllegalArgumentException` ou `BadRequestException` :
leur message s'affichera désormais, ce que la règle « un 400 affiche le message du
serveur » couvre.

### 6. « Update Book » s'active sur une saisie dans l'éditeur ou les genres

`book-form-bks.js` : ajouter à `#publisher` et `#genres` le même
`@input=${() => { this.requestUpdate(); }}` que `#title` et `#authors`. Ne pas toucher au
premier rendu du bouton (avant que `updated()` pose `#type`) : la spec le laisse tel quel.

### 7. `maxlength="255"` sur les cinq champs

- `book-form-bks.js` : `maxlength="255"` sur `#title`, `#publisher`, `#sectionName`. Les
  `pattern` restent tels quels (celui de `#sectionName` dit `{1,500}`, sans effet
  au-delà de 255 ; non demandé).
- `web/src/features/copy/new-copy-modal-bks/new-copy-modal-bks.js` : `maxlength="255"` sur
  `#new-copy-section`.
- `web/src/features/copy/copy-section-modal-bks/copy-section-modal-bks.js` :
  `maxlength="255"` sur `#new-section-name`.
- Pas de `maxlength` sur `#authors` ni `#genres` (décision de la spec).

### 8. Vérifications

- `./mvnw -q test` depuis `server/` (`docker compose up -d db`).
- `npm run lint` dans `web/` (`npm run format` si le formatage échoue).
- `npm run test:e2e -- test/e2e/book-text-limits.spec.js test/e2e/edit-book.spec.js` dans
  `web/` — jamais en même temps que la suite du back (`NOTES.md`, `run-e2e-backend.sh`
  recompile `server/target`).
- Backend démarré une fois : `ddl-auto=validate` passe (aucune migration).

---

## Trace des critères d'acceptation

| Critère de la spec | Étape |
|---|---|
| Limites JSON en annotations sur les quatre requêtes, répondues par `handleValidationExceptions` | 1, 2 |
| Refus de l'ISBN de couverture : 400 au format `ApiError` | 3 |
| Aucune migration | — (aucune étape n'en écrit) |
| `maxlength="255"` sur `title`, `publisher`, `sectionName`, `#new-copy-section`, `#new-section-name` | 7 |
| Plus aucun 500 par la longueur de ces champs | 2, 3 |
| `.bru` inchangés, ou citant le nouveau message s'ils documentent une erreur de validation | 4 |
| Critères permanents | 8 |

Les étapes 5 et 6 ne servent aucun critère mais deux décisions de la spec (« un 400
affiche le message du serveur », « Update Book s'active aussi sur les genres ou
l'éditeur ») et le scénario de la modification. Aucune étape hors du périmètre.

---

## Où ça risque de casser

- **Étape 2, `@Size` au mauvais endroit** : posé sur le paramètre `Set<String>` au lieu de
  l'argument de type, le test de l'auteur trop long reçoit 201 (la colonne `citext` accepte
  tout), pas 400. Si le test reçoit 400 avec `size must be between 0 and 255`, le
  `message` manque.
- **Plusieurs valeurs trop longues dans une même requête** : messages joints par `"; "`
  dans un ordre non garanti, et répétés par élément fautif. Les tests n'en envoient qu'une.
- **Étape 3 placée dans le contrôleur avant le test du mode démo** : `CoverApiDemoModeTest`
  enverrait toujours un ISBN valide, donc rien ne casse, mais l'ordre « démo d'abord »
  serait inversé sans raison. Placée par `@Size` sur le paramètre : 500, pas 400.
- **Étape 5** : si le `catch` de `updateBook` est conservé, `err.status` est `undefined`
  et la modale garde le message fixe — le test de la modification échoue sur le texte.
- **Étape 6 oubliée** : le test de la modification expire sur le clic de « Update Book »
  (bouton désactivé), sans message d'erreur visible.
- **Bout en bout, titre en double** : la création refuse un titre déjà présent (409) ; le
  test de l'auteur trop long doit utiliser `uniqueTitle`, sinon il voit la modale de
  conflit au lieu du message.

---

## Problèmes trouvés dans la spec

Aucun. Les deux problèmes du plan précédent (prémisse sur `author.name` / `genre.name`,
bouton « Update Book ») sont réglés par l'amendement : la spec décrit les types Flyway,
vérifiés sur `booksnap_db` reconstruite, et décide l'activation du bouton.
