# US-07 — Plan d'implémentation

[← Spec](US-07-longueur-comptes-recherches-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin à travers le
> code tel qu'il était le 17/12/2026 et pourra être supprimé une fois la story livrée.

## État des lieux

- **Comptes** : `CreateUserRequest` et `UpdateUserRequest` (`domain/user/api/dto`) sont
  pris en `@RequestBody @Valid` par `UserController.createUser` / `updateUser` ; un refus
  arrive à `GlobalExceptionHandler.handleValidationExceptions` (400, `ApiError`, messages
  des `FieldError` joints par `"; "` — les erreurs globales, `ObjectError`, n'y figurent
  pas). `email` porte `@NotBlank @Email @Pattern`, `parentEmail` `@Email @Pattern`, `house`
  rien. **Leur constructeur compact appelle `trim(email)`, `blankToNull(house)`,
  `blankToNull(parentEmail)` avant la validation** : une annotation posée sur ces
  composants juge la valeur nettoyée, alors que la spec veut la longueur de la valeur
  reçue. Les seuls lecteurs de ces trois composants sont `UserServiceImpl.createUser` et
  `updateUser` (8 appels `request.email()` / `house()` / `parentEmail()`) ; aucun test ne
  construit ces requêtes en Java (tous passent par du JSON). Le formulaire nettoie déjà
  chaque champ avant l'envoi (`account-modal-bks`, `value.trim()`) : le `trim` serveur ne
  sert qu'aux appels directs de l'API. Les messages vivent dans `AccountFieldRules`,
  classe `final` package-private, importée en `static`.
- **Mot de passe** : `PasswordPolicy.violation` ne connaît que le minimum (12) ;
  `validate` lève `PasswordRejectedException`, que `handlePasswordRejected` répond 400
  avec le message tel quel. Appelants : `PasswordServiceImpl.changePassword` (après la
  vérification du mot de passe actuel) et `AdminBootstrapRunner` (`violation`, arrêt au
  démarrage). Les mots de passe de bootstrap configurés (`application.properties`,
  `docker-compose.yml`) font moins de 64 caractères.
- **bcrypt** : vérifié par un essai direct contre `spring-security-crypto` 6.4.4 — `matches`
  comme `encode` lèvent `IllegalArgumentException: password cannot be more than 72 bytes`
  au-delà de 72 octets ; 70 caractères ASCII passent. Cette exception, qui n'est pas une
  `AuthenticationException`, traverse `ProviderManager` et arrive aujourd'hui à
  **`handleIllegalArgumentException` : 400 avec le message de la bibliothèque**, pas un 500
  — à la connexion comme au changement de mot de passe. À la connexion,
  `DaoAuthenticationProvider` appelle `matches` même pour un email inconnu.
- **Connexion** : un seul chemin, `AuthController.login` → `authenticationManager.authenticate`.
  `LoginRequest` porte `@NotBlank` sur les deux champs (un corps vide répond 400 avant le
  contrôleur, ce qu'affirme `ApiAuthorizationMatrixTest`). Un email de 255 caractères
  répond **déjà** 401 : `findByEmail` ne trouve rien (vérifié en psql : la comparaison au
  domaine `email` ne déclenche pas son `CHECK`), et le mot de passe court passe `matches`.
- **Paramètres de requête** : aucun n'est contrôlé. `q` : `BookController.searchBooks`,
  `BorrowingController.getBorrowings`, `HoldController.getHolds`, `UserController.getUsers`
  (`required = false`), `UserController.searchUsers` et `GenreController.searchGenres`
  (requis). `genres` : `BookController.searchBooks` (`List<String>`). `fields` :
  `BookController.getBook`, `CopyController.getCopy`. `UserController` et
  `GenreController` ne sont pas `@Validated`, les autres le sont.
- **`BadRequestException` préfixe « Bad request: »** et une contrainte sur un
  `@RequestParam` répond 500 (`NOTES.md`, deux entrées vérifiées) : le motif à suivre est
  celui d'US-05, une exception dédiée et son handler (`InvalidCoverIsbnException`,
  `handleInvalidCoverIsbn`).
- **Droits** : `GET /api/v1/users` et la page Users sont réservés à l'administrateur
  (`SecurityConfig`, `booksnap-app.js` `adminOnly`) ; `GET /users/search`, `/borrowings`,
  `/holds` au personnel ; `/books/search`, `/genres/search`, `/books/{id}`, `/copies/{id}`
  à tout compte connecté.
- **Front** : aucun des champs cités n'a `maxlength`. `account-modal-bks._textField`
  accepte déjà un `maxLength` (utilisé pour les noms, `NAME_MAX_LENGTH = 255`) ; la maison
  est un `<input id="account-house">` écrit à la main dans `_houseTpl`. `account-view`
  affiche le `message` de toute erreur autre que 409 (`changePassword` dans
  `web/src/api/auth.js` jette déjà `errorData.message` avec `error.status`). Ailleurs, le
  motif est un `maxlength="255"` littéral (`book-form-bks`, `library-section-bks`).
- **Bruno** : `server/API/AuthController/change-password.bru` liste les règles du 400
  (« shorter than 12 characters, or equal to the current one ») : à compléter (critère 7).

---

## Choix de conception

- **Les deux requêtes de compte gardent la valeur reçue de `email`, `house` et
  `parentEmail` dans leurs composants, et exposent la valeur nettoyée par des getters
  `getEmail()`, `getHouse()`, `getParentEmail()`, qui portent les contraintes de format.**
  Les composants portent `@NotBlank` et `@Size` (longueur reçue) ; Hibernate Validator
  valide aussi les getters comme des propriétés du même nom, si bien que chaque refus est
  un `FieldError` du champ `email`, `house` ou `parentEmail`, répondu par
  `handleValidationExceptions` (critère 1). `UserServiceImpl` lit les getters au lieu
  des accesseurs. Le prénom et le nom ne changent pas. Écart au motif du projet : jusqu'ici,
  un composant de requête contient la valeur nettoyée et toute contrainte la juge ; ici
  `email()` rend la valeur brute et `getEmail()` la valeur nettoyée — un lecteur qui
  prendrait `request.email()` enregistrerait un email entouré d'espaces, que le domaine
  `email` refuse (500).
  Rejeté : **(a)** une contrainte de format maison (`@AccountEmail`, qui nettoie avant de
  vérifier) sur le composant brut, et le `trim` déplacé dans `UserServiceImpl` — même
  dualité, plus une annotation et son validateur à écrire, et le nettoyage loin de la
  requête ; **(b)** un `@JsonCreator` qui range la longueur reçue dans un composant de
  plus (`receivedEmailLength`…) — des composants sans sens métier dans le contrat de la
  requête ; **(c)** passer ces requêtes en classes avec deux champs (brut, nettoyé) —
  sort du motif « requête = record » de tout le projet ; **(d)** une contrainte de niveau
  classe — son erreur est un `ObjectError`, que `handleValidationExceptions` n'affiche
  pas. Revenir en arrière coûte peu : deux records et huit appels dans un service, aucune
  donnée ni contrat externe. Stories suivantes : aucune dans la feature ; toute règle
  future « sur la valeur reçue » d'un autre champ de compte suivrait ce modèle.

Le reste suit un motif existant et se défait sans coût : les paramètres de requête comme le
refus de l'ISBN de couverture d'US-05 (contrôle dans le code, exception dédiée, handler
400), la règle du mot de passe dans `PasswordPolicy`, la garde de connexion par une
`BadCredentialsException` que le handler existant répond 401.

---

## Test map

Le nom de chaque test commence par `feat-12: ` suivi du titre du scénario en anglais
(ex. `feat-12: a house over 255 characters is refused with its message`).

Règles communes aux tests back de cette story :

- `@SpringBootTest` + `@AutoConfigureMockMvc` + `@Transactional` (rollback ; base de
  développement chargée du jeu de démo), mode démo désactivé (défaut). Écritures avec
  `.with(csrf())` et `contentType(MediaType.APPLICATION_JSON)`.
- **Une seule valeur fautive par requête** : `handleValidationExceptions` joint tous les
  messages par `"; "` dans un ordre non garanti ; avec une seule erreur, `$.message` est
  exactement le message attendu.
- **Un email « valide » de 254 ou 255 caractères doit passer `@Email` (Hibernate
  Validator) et le motif du domaine** : partie locale de 64 caractères au plus, étiquettes
  de domaine de 63 au plus, lettres seules. Ex. pour 255 : `<64 lettres>@<63 lettres>.<63
  lettres>.<62 lettres>` ; pour 254, dernière étiquette de 61. Rendre la partie locale
  unique (lettres aléatoires) pour ne pas heurter « An account already uses this email. »
  (409). Sinon la réponse joint « Enter a valid email address. » au message attendu.
- Textes de longueur exacte faits de lettres ASCII (sauf le scénario des « é »).
- Les comptes de démo : `librarian@example.com` / `booksnap-librarian`. Pour agir « en
  tant que » ce compte sur `POST /api/v1/auth/password`, le principal doit être un
  `AuthenticatedUser` : `user(new AuthenticatedUser(userRepository.findByEmail(email).orElseThrow(), "irrelevant"))`,
  comme `DemoAccountProtectionTest.as`. Une connexion se fait par
  `POST /api/v1/auth/login` (`{"email", "password"}`, `csrf()`), sans principal.

| Scénario | Niveau | Fichier de test | Pilote | Mise en place |
|---|---|---|---|---|
| une maison de plus de 255 caractères est refusée avec son message | back integration | `server/src/test/java/net/booksnap/domain/user/api/UserTest.java` (existant) | `POST /api/v1/users` avec un élève (`role: "user"`, `keyStage: "ks_1"`, email unique) et `house` de 256 lettres ; `PUT /api/v1/users/{id}` (corps `UpdateUserRequest` d'élève) avec `house` de 256 lettres. Attendu : 400, `$.message` = `House must be at most 255 characters.` ; création : aucun compte de cet email (`countAccounts`) ; modification : la ligne du compte inchangée (`accountRecord(id)` avant / après) | helpers de la classe : `create(admin(), json)`, `update(admin(), id, json)`, `insertStudent(email)`, `countAccounts`, `accountRecord` |
| un email de plus de 254 caractères est refusé avec son message | back integration | même fichier | `POST /api/v1/users` (personnel, `staffBody("librarian", <email de 255>)`) et `PUT /api/v1/users/{id}` (`studentBody(<email de 255>)`). Attendu : 400, `$.message` = `Email must be at most 254 characters.` ; aucun compte créé (`countAccounts`) ; compte modifié inchangé (`accountRecord`) | règles communes ; compte à modifier inséré par `insertStudent` |
| un email de 254 caractères est accepté | back integration | même fichier | `POST /api/v1/users` (`staffBody("librarian", <email de 254>)`). Attendu : 201, `$.email` égal à l'email entier, et `SELECT email::text FROM users WHERE id = ?` égal aussi | règles communes |
| la longueur d'un email de compte se compte avant que ses espaces soient retirés | back integration | même fichier | `POST /api/v1/users` (`staffBody("librarian", " " + <email valide de 254>)` : une espace devant, 255 caractères reçus). Attendu : 400, `$.message` exactement `Email must be at most 254 characters.` (sans « Enter a valid email address. » : le format est jugé sur la valeur nettoyée, qui est valide) ; aucun compte de l'email nettoyé (`countAccounts(<email de 254>)`) | règles communes |
| un email de parent de plus de 254 caractères est refusé avec son message | back integration | même fichier | `POST /api/v1/users` (élève, `parentEmail` de 255) et `PUT /api/v1/users/{id}` (élève, `parentEmail` de 255). Attendu : 400, `$.message` = `Parent email must be at most 254 characters.` | règles communes ; compte à modifier par `insertStudent` |
| un nouveau mot de passe de plus de 64 caractères est refusé avec son message | back integration | `server/src/test/java/net/booksnap/domain/auth/api/SignInAndPasswordChangeTest.java` (nouveau) | `POST /api/v1/auth/password` en tant que `librarian@example.com`, `{"currentPassword": "booksnap-librarian", "newPassword": <65 lettres>}`. Attendu : 400, `$.message` = `Password must be at most 64 characters long` ; puis `POST /api/v1/auth/login` avec `booksnap-librarian` → 200 | règles communes |
| un nouveau mot de passe de 64 caractères est accepté | back integration | même fichier | même appel avec `newPassword` de 64 lettres. Attendu : 204 ; puis `POST /api/v1/auth/login` avec ce mot de passe → 200 | règles communes |
| un nouveau mot de passe de plus de 72 octets est refusé même sous 64 caractères | back integration | même fichier | même appel avec `newPassword` = `"é".repeat(40)`. Attendu : 400, `$.message` = `Password must be at most 72 bytes long; accented letters count as two` | règles communes ; le corps JSON part en UTF-8 |
| un mot de passe actuel de plus de 72 octets est un mot de passe actuel incorrect | back integration | même fichier | `POST /api/v1/auth/password`, `currentPassword` de 73 lettres, `newPassword` valide (`"a-brand-new-password"`). Attendu : `$.message` = `Current password is incorrect` (400) ; `password_hash` du compte (`SELECT password_hash FROM auth_identity WHERE provider = 'local' AND user_id = ?`) identique avant / après | règles communes ; `entityManager.flush()` avant la seconde lecture SQL |
| une connexion avec un mot de passe de plus de 72 octets est un identifiant incorrect | back integration | même fichier | `POST /api/v1/auth/login` `{"email": "librarian@example.com", "password": <73 lettres>}`. Attendu : 401, `$.message` = `Invalid email or password` | règles communes |
| une connexion avec un email de plus de 254 caractères est un identifiant incorrect | back integration | même fichier | `POST /api/v1/auth/login` avec un email de 255 caractères (forme valide, voir règles communes) et `booksnap-librarian`. Attendu : 401, `$.message` = `Invalid email or password`. **Passe déjà avant le build** (l'email est inconnu) : c'est attendu | règles communes |
| un mot de passe existant de 65 à 72 caractères permet toujours de se connecter | back integration | même fichier | avant toute lecture JPA, `UPDATE auth_identity SET password_hash = ? WHERE provider = 'local' AND user_id = (SELECT id FROM users WHERE email = 'librarian@example.com')`, le hash venant du bean `PasswordEncoder` (`encode` de 70 lettres) ; puis `POST /api/v1/auth/login` avec ces 70 lettres. Attendu : 200 | `@Autowired PasswordEncoder`, `JdbcTemplate` |
| une recherche de plus de 255 caractères est refusée avec son message | back integration | `server/src/test/java/net/booksnap/domain/common/api/SearchParameterLimitsTest.java` (nouveau) | `GET` avec `.param("q", <256 lettres>)` sur `/api/v1/books/search`, `/api/v1/borrowings`, `/api/v1/holds`, `/api/v1/users/search`, `/api/v1/genres/search` en bibliothécaire, et `/api/v1/users` **en administrateur** (réservé). Attendu, pour chacun : 400, `$.status` 400, `$.message` = `Search must be at most 255 characters.`, `$.path` le chemin appelé | `user("librarian@example.com").roles("LIBRARIAN")`, `user("admin@example.com").roles("ADMIN")` ; un test paramétré convient |
| une recherche de 255 caractères est acceptée | back integration | même fichier | `GET /api/v1/books/search?q=<255 lettres>` en bibliothécaire. Attendu : 200 | idem |
| un filtre de genre de plus de 255 caractères est refusé avec son message | back integration | même fichier | `GET /api/v1/books/search` avec `.param("genres", <256 lettres>)` (une seule valeur, sans virgule : Spring découpe sur les virgules). Attendu : 400, `$.message` = `Genre filters must be at most 255 characters.` | idem |
| une projection `fields` de plus de 255 caractères est refusée avec son message | back integration | même fichier | `GET /api/v1/books/{bookId}` et `GET /api/v1/copies/{copyId}` avec `.param("fields", <256 lettres>)`. Attendu : 400, `$.message` = `Fields must be at most 255 characters.` | ids existants : `SELECT id FROM book WHERE deleted_at IS NULL ORDER BY id LIMIT 1`, de même pour `copy` |
| le formulaire d'un compte coupe la maison à 255 caractères et les emails à 254 | end-to-end | `web/test/e2e/create-account.spec.js` (existant) | `openNewAccountModal(page)` ; rôle Student (`roleSelect`) ; `field(page, 'House')`, `field(page, 'Email')`, `field(page, 'Parent email')` remplis par `fill` d'un texte de 300 lettres. Attendu : la maison vaut les 255 premiers caractères, chaque email les 254 premiers | helpers du fichier (`openNewAccountModal`, `field`, `roleSelect`) ; rien n'est créé, le nettoyage `afterEach` existant suffit |
| le changement de mot de passe coupe le nouveau mot de passe à 64 caractères et l'actuel à 72 | end-to-end | `web/test/e2e/change-password.spec.js` (nouveau) | `/account` ; `#currentPassword`, `#newPassword`, `#confirmPassword` remplis de 100 lettres. Attendu : l'actuel vaut les 72 premiers, le nouveau et la confirmation les 64 premiers | `signIn(page, ACCOUNTS.librarian)` (`support/sign-in.js`, `support/accounts.js`) ; rien n'est envoyé |
| le formulaire de connexion coupe l'email à 254 caractères et le mot de passe à 72 | end-to-end | `web/test/e2e/sign-in.spec.js` (nouveau) | `/login` sans session ; `#email` et `#password` remplis de 300 lettres. Attendu : l'email vaut les 254 premiers, le mot de passe les 72 premiers | aucune. `#email` est `type="email"` : si `fill` ne coupait pas, `page.keyboard.insertText` (respecte aussi `maxlength`, `NOTES.md`) |
| les champs de recherche s'arrêtent à 255 caractères | end-to-end | `web/test/e2e/search-fields.spec.js` (nouveau) | 300 lettres collées par `fill` dans : catalogue `/catalog`, `search-bar-bks` `input[name="search"]` et `input[name="genre"]` ; `/users`, `users-view` `input[name="search"]` ; `/borrowings`, `borrowing-view` `input[name="search"]` ; modale de prêt (catalogue : `searchCatalogFor`, `expandBook`, `copyRow(page, code)` → « More actions » → menuitem « Borrow book » → bouton « Yes » → `loan-modal-bks` `input[name="student-search"]`) ; modale de réservation (copie prêtée par `borrow(page, copyId)`, puis « More actions » → menuitem « Hold a book » → `hold-modal-bks` `input[name="student-search"]`). Attendu : chaque champ vaut les 255 premiers caractères | **`signIn(page, ACCOUNTS.admin)`** : le scénario veut l'administrateur pour la recherche des comptes (page Users réservée), et il a accès à tout le reste — un seul compte pour tout le test. Livres créés par `createBook(page, prefix)` (`support/lifecycle-fixtures.js`, bibliothèque 1, rend `bookId`, `copyId`, `code`, `title`) — un pour le prêt, un autre prêté pour la réservation |
| un nouveau mot de passe trop chargé d'accents affiche le message du serveur | end-to-end | `web/test/e2e/change-password.spec.js` (nouveau) | `/account` ; `#currentPassword` = `E2E_PASSWORD`, `#newPassword` et `#confirmPassword` = `"é".repeat(40)` ; bouton « Change password » (`exact: true`). Attendu : `account-view error-message-bks.error` (rôle `alert`) affiche `Password must be at most 72 bytes long; accented letters count as two` | `signIn(page, ACCOUNTS.librarian)` ; `E2E_PASSWORD` (`support/accounts.js`). Le refus ne change rien en base |

### Tests existants que cette story change

Aucun. Aucun test n'envoie de maison, d'email, de recherche, de filtre de genre ou de
`fields` trop longs, ni de mot de passe de plus de 64 caractères ou 72 octets
(`PasswordServiceImplTest` utilise des mots de passe courts ; `TemporaryPasswordGenerator`
en produit de 16). `ApiAuthorizationMatrixTest` appelle les recherches sans `q` long et la
connexion avec un corps vide (400 inchangé : la garde vient après la validation).
Les tests du nettoyage des comptes restent vrais sans changement et doivent passer :
`create-account.spec.js` « feat-09: spaces around the fields are removed » (le formulaire
nettoie avant l'envoi), « feat-09: an invalid address is refused », et dans `UserTest`
« feat-09: the API refuses an incomplete account » / « …an invalid update » (emails
invalides, prénom blanc).

### Non automatisé

Aucun.

---

## Étapes

### 1. Le maximum du mot de passe dans `PasswordPolicy`

`server/src/main/java/net/booksnap/domain/auth/service/PasswordPolicy.java` :

```java
public static final int MAXIMUM_LENGTH = 64;
public static final int MAXIMUM_BYTES = 72;

public static boolean fitsTheHash(String password) // UTF-8 byte count <= MAXIMUM_BYTES
```

`violation` : après le minimum, `password.length() > MAXIMUM_LENGTH` →
`"Password must be at most " + MAXIMUM_LENGTH + " characters long"` ; puis
`!fitsTheHash(password)` → `"Password must be at most 72 bytes long; accented letters count as two"`.
Les deux passent par `validate`, donc par `PasswordRejectedException` (critère 2), et
valent pour `AdminBootstrapRunner`.

`fitsTheHash` est **statique** : `AuthController` en a besoin, et lui injecter
`PasswordPolicy` changerait son constructeur, que `AuthControllerChangePasswordTest`
appelle à la main (`NOTES.md`) — le test ne compilerait plus, et l'implémenteur n'y touche
pas. Compter en `StandardCharsets.UTF_8`.

### 2. Un mot de passe actuel de plus de 72 octets est incorrect

`PasswordServiceImpl.changePassword` : juste avant `passwordEncoder.matches(currentPassword, currentHash)`,
si `!PasswordPolicy.fitsTheHash(currentPassword)`, journaliser comme le refus voisin
(sans la valeur) et lever `InvalidCurrentPasswordException`. L'ordre « mot de passe actuel
d'abord » est conservé. Le second `matches(newPassword, currentHash)` vient après
`passwordPolicy.validate(newPassword)` : il ne voit plus que des mots de passe de 72
octets au plus.

### 3. Les limites de la maison et des emails, comptées sur la valeur reçue

`AccountFieldRules` devient `public` (la classe seulement), avec :

```java
public static final int EMAIL_MAX_LENGTH = 254;
static final int HOUSE_MAX_LENGTH = 255;
static final String HOUSE_TOO_LONG = "House must be at most 255 characters.";
static final String EMAIL_TOO_LONG = "Email must be at most 254 characters.";
static final String PARENT_EMAIL_TOO_LONG = "Parent email must be at most 254 characters.";
```

Dans `CreateUserRequest` et `UpdateUserRequest` (voir « Choix de conception ») :

- Le constructeur compact ne nettoie plus que `firstName` et `lastName` ; `email`,
  `house` et `parentEmail` restent tels que reçus.
- Composants (valeur reçue) : `email` garde `@NotBlank` et prend
  `@Size(max = EMAIL_MAX_LENGTH, message = EMAIL_TOO_LONG)` ; `house` prend
  `@Size(max = HOUSE_MAX_LENGTH, message = HOUSE_TOO_LONG)` ; `parentEmail` prend
  `@Size(max = EMAIL_MAX_LENGTH, message = PARENT_EMAIL_TOO_LONG)`. Les `@Email` et
  `@Pattern` quittent les composants.
- Getters (valeur nettoyée), qui reçoivent les contraintes de format :

  ```java
  @Email(message = INVALID_EMAIL)
  @Pattern(regexp = EMAIL_DOMAIN_PATTERN, message = INVALID_EMAIL)
  public String getEmail() { return trim(email); }

  public String getHouse() { return blankToNull(house); }

  @Email(message = INVALID_EMAIL)
  @Pattern(regexp = EMAIL_DOMAIN_PATTERN, message = INVALID_EMAIL)
  public String getParentEmail() { return blankToNull(parentEmail); }
  ```

  Le préfixe `get` est ce qui fait valider la méthode par Hibernate Validator, comme une
  propriété du même nom : le `FieldError` porte `email`, `house` ou `parentEmail`
  (critère 1). Un accesseur de record redéfini (`email()`) ne serait pas validé, et
  rendrait une autre valeur que le composant.
- Le commentaire du constructeur de `CreateUserRequest` (« Trimmed here so that
  @NotBlank judges the value that will be stored… ») est à réécrire : il dit maintenant
  pourquoi ces trois champs ne sont nettoyés que par leur getter — la longueur juge la
  valeur reçue, le format et l'enregistrement la valeur nettoyée. En anglais, court.

Comportements gardés, à ne pas casser : `@NotBlank` sur la valeur reçue donne le même
résultat qu'après `trim` ; un email blanc ou vide échoue encore à `@NotBlank` et à
`@Pattern` (sur `""`), comme aujourd'hui ; un email de parent blanc devient `null` par le
getter et passe, comme aujourd'hui.

`UserServiceImpl.createUser` et `updateUser` : remplacer les huit `request.email()`,
`request.house()`, `request.parentEmail()` par `getEmail()`, `getHouse()`,
`getParentEmail()` (`existsByEmail`, `existsByEmailAndIdNot`, la comparaison
`emailChanged`, les `set…`). Aucun autre lecteur (`grep` fait).

### 4. La garde de la connexion

`AuthController.login`, avant `authenticationManager.authenticate` : si
`loginRequest.email().length() > AccountFieldRules.EMAIL_MAX_LENGTH` ou
`!PasswordPolicy.fitsTheHash(loginRequest.password())`, lever
`new BadCredentialsException("Bad credentials")`. `handleAuthenticationException` répond
401 « Invalid email or password » et ne journalise que « Bad credentials » : ni l'email ni
le mot de passe reçus. `@Valid` a déjà refusé un champ vide ou nul, donc les deux valeurs
sont non nulles ici. Le seuil est 72 octets, jamais 64 caractères (décision de la spec).

### 5. Le refus d'un paramètre trop long

- `server/src/main/java/net/booksnap/exception/common/QueryParameterTooLongException.java` :
  `RuntimeException` dont le constructeur prend le message.
- `GlobalExceptionHandler` : `handleQueryParameterTooLong`, 400, `ApiError` avec
  `ex.getMessage()` — même forme que `handleInvalidCoverIsbn` (critère 3).
- `server/src/main/java/net/booksnap/domain/common/api/QueryParameterRules.java`, classe
  `final` de constantes et de contrôles statiques :

  ```java
  public static final int MAX_LENGTH = 255;
  public static final String SEARCH_TOO_LONG = "Search must be at most 255 characters.";
  public static final String GENRE_FILTERS_TOO_LONG = "Genre filters must be at most 255 characters.";
  public static final String FIELDS_TOO_LONG = "Fields must be at most 255 characters.";

  public static void requireAtMostMaxLength(String value, String message)          // null passes
  public static void requireEachAtMostMaxLength(Collection<String> values, String message) // null passes
  ```

Pas d'annotation `@Size` sur les `@RequestParam` : `ConstraintViolationException` (ou
`HandlerMethodValidationException` sur les deux contrôleurs non `@Validated`) n'a pas de
handler — 500 (`NOTES.md`). Pas de `BadRequestException` : son préfixe « Bad request: »
casserait le message exact.

### 6. Les contrôleurs appellent le contrôle, sur la valeur reçue

En première instruction de chaque méthode, avant tout `trim` ou appel de service :

- `BookController.searchBooks` : `q` (`SEARCH_TOO_LONG`), `genres` (`requireEach…`,
  `GENRE_FILTERS_TOO_LONG`).
- `BookController.getBook` : `fields` (`FIELDS_TOO_LONG`), avant le test
  `fields == null || fields.trim().isEmpty()`.
- `CopyController.getCopy` : `fields`.
- `BorrowingController.getBorrowings`, `HoldController.getHolds`, `UserController.getUsers`,
  `UserController.searchUsers`, `GenreController.searchGenres` : `q`.

Appels statiques : aucun constructeur de contrôleur ne change (les tests standalone de
`UserController` le construisent à la main). Un `q` requis absent reste un 500 : la
liaison échoue avant la méthode, comme aujourd'hui (vigilance de la spec).

### 7. Bruno

`server/API/AuthController/change-password.bru`, bloc `docs`, ligne du 400 : les règles
deviennent « shorter than 12 characters, longer than 64 characters or 72 bytes (accented
letters count as two), or equal to the current one ». Aucun autre `.bru` (critère 7).

### 8. `maxlength` sur les champs

- `web/src/features/user/account-modal-bks/account-modal-bks.js` : constantes
  `EMAIL_MAX_LENGTH = 254` et `HOUSE_MAX_LENGTH = 255` à côté de `NAME_MAX_LENGTH` ;
  `this._textField('email', 'Email', 'email', 'email', EMAIL_MAX_LENGTH)` et de même pour
  `parentEmail` ; `maxlength=${HOUSE_MAX_LENGTH}` sur `#account-house` (`_houseTpl`).
- `web/src/views/account-view/account-view.js` : à côté de `MINIMUM_PASSWORD_LENGTH`,
  `MAXIMUM_PASSWORD_LENGTH = 64` sur `#newPassword` et `#confirmPassword`, et
  `CURRENT_PASSWORD_MAX_LENGTH = 72` sur `#currentPassword`.
- `web/src/views/login-view/login-view.js` : `maxlength="254"` sur `#email`,
  `maxlength="72"` sur `#password`.
- `maxlength="255"` : `search-bar-bks` (`search`, `genre`), `users-view` (`search`),
  `borrowing-view` (`search`), `loan-modal-bks` et `hold-modal-bks` (`student-search`).

### 9. Vérifications

- `./mvnw -q test` depuis `server/` (`docker compose up -d db`).
- `npm run lint` dans `web/` (`npm run format` si le formatage échoue).
- `npm run test:e2e -- test/e2e/create-account.spec.js test/e2e/change-password.spec.js test/e2e/sign-in.spec.js test/e2e/search-fields.spec.js`
  dans `web/`, **après** la suite du back, jamais en même temps (`NOTES.md`).
- Backend démarré une fois : `ddl-auto=validate` passe (aucune migration, critère 5).

---

## Trace des critères d'acceptation

| Critère de la spec | Étape |
|---|---|
| Refus de `house`, `email`, `parentEmail` : 400 de `handleValidationExceptions`, message rattaché au champ | 3 |
| Maximum du mot de passe dans `PasswordPolicy`, refus par `PasswordRejectedException` | 1 |
| Refus de `q`, `genres`, `fields` : 400 au format `ApiError` | 5, 6 |
| Plus de 500 par la longueur ; rien n'atteint bcrypt au-delà de 72 octets | 1, 2, 4, 5, 6 |
| Aucune migration | — (aucune étape n'en écrit) |
| `maxlength` sur chaque champ des scénarios de formulaire | 8 |
| `change-password.bru` cite le nouveau message | 7 |
| Critères permanents | 9 |

Aucune étape hors du périmètre. La garde de l'email à la connexion (étape 4) ne change pas
la réponse (déjà 401) mais sert la décision « aucun texte reçu ne dépasse sa limite ».

---

## Où ça risque de casser

- **Étape 2 placée après `matches`** : le test du mot de passe actuel reçoit 400 « password
  cannot be more than 72 bytes » (le handler des `IllegalArgumentException`), pas
  « Current password is incorrect ».
- **Étape 4 oubliée ou placée après `authenticate`** : même symptôme à la connexion, 400
  au lieu de 401.
- **Étape 1, octets comptés avec le jeu de caractères par défaut** : sur une JVM non
  UTF-8, 40 « é » peuvent compter 40 octets et passer. Toujours `UTF_8`.
- **Emails de test qui ne passent pas `@Email`** : partie locale de plus de 64 caractères
  ou étiquette de plus de 63 — `$.message` joint « Enter a valid email address. » au
  message attendu.
- **Étape 3, `@Size` laissé sur un composant encore nettoyé par le constructeur** : le
  scénario de l'espace reçoit 201 (254 caractères après `trim`). **`@Email`/`@Pattern`
  laissés sur le composant brut** : le même scénario reçoit les deux messages joints
  (l'espace rend le format invalide), et un email envoyé avec des espaces par l'API, accepté
  aujourd'hui, devient refusé. **Un appel `request.email()` oublié dans `UserServiceImpl`** :
  la création d'un email entouré d'espaces répond 500 (le `CHECK` du domaine `email`
  refuse l'espace) — aucun scénario de la story ne l'attrape ; seul un `grep` des
  accesseurs le garantit.
- **Étape 3, Jackson et les getters** : vérifié par un essai jetable sur le classpath du
  projet (Jackson et Hibernate Validator 8.0.2) — un record avec `getEmail()` se
  désérialise par son constructeur canonique, `@Size` sur le composant juge la valeur
  reçue, les contraintes du getter la valeur nettoyée, et les deux violations portent le
  chemin `email`. Ne pas
  mettre `@JsonIgnore` sur ces getters : Jackson ignorerait toute la propriété `email`,
  paramètre du constructeur compris, et le champ arriverait `null`.
- **Étape 6 avec `@Size` sur le paramètre** : 500 « Internal server error ».
- **`genres` avec une virgule** : Spring découpe la valeur, aucun élément ne dépasse, 200.
- **Bout en bout, page Users en bibliothécaire** : redirigé, le champ n'existe pas, le test
  expire.

---

## Problèmes trouvés dans la spec

Aucun. Les deux problèmes de la première version du plan sont réglés par l'amendement du
17/12/2026 : la longueur des champs de compte se compte avant le `trim()` (décision
maintenue par l'utilisateur, nouveau scénario, critère 1 réécrit — le plan suit, étape 3 et
« Choix de conception ») ; les recherches de comptes se font en administrateur.
