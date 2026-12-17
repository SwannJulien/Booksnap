# Mode démo — notes

- **`TRUNCATE … CASCADE` ne suit que les tables qui référencent celles de la liste : une table seulement référencée (`library`, `cover`) n'est vidée que si elle y est nommée** — au 2026-12-15, `reset.sql` ne nomme ni l'une ni l'autre
  `server/sql/reset.sql` (liste du `TRUNCATE`), `\d library` (aucune clé étrangère sortante).
  Found: plan US-01, 2026-12-15. Affects: toute table ajoutée au schéma — à ajouter à `reset.sql`, sinon elle survit à la remise à zéro.

- **Le journal date ses lignes par le défaut de colonne `occurred_at DEFAULT now()` ; aucun trigger ne l'écrit, et `detail.returned_at` / `detail.lost_at` valent aussi `now()`**
  `server/src/main/resources/db/migration/V10__lifecycle_event.sql` (`CREATE TABLE lifecycle_event`), `V14__borrowing_lost_triggers.sql` (`fn_log_borrowing_event`).
  Found: plan US-01, 2026-12-15. Affects: tout chargement de données passées en SQL — sans précaution, tout l'historique est daté du jour du chargement.

- **L'historique n'apparie un `copy_status_changed` à son événement métier que s'ils ont exactement le même `occurredAt`**
  `server/src/main/java/net/booksnap/domain/lifecycle/repository/LifecycleEventRepository.java` (`NOT_A_TWIN`).
  Found: plan US-01, 2026-12-15. Affects: quiconque écrit ou date des événements autrement que par une seule instruction — l'historique montre alors deux lignes par emprunt.

- **psql ne substitue pas ses variables (`:'name'`) à l'intérieur d'un corps `$$ … $$`**
  `server/sql/e2e-accounts.sql` (n'utilise `:'password'` qu'hors bloc), `server/scripts/load-e2e-accounts.sh` (`-v password=`).
  Found: plan US-01, 2026-12-15. Affects: tout fichier SQL chargé par `db_exec -v` qui contient un bloc `DO` — passer la valeur par `set_config` et la relire par `current_setting`.

- **Les ordonnanceurs lisent `LocalDate.now()`, le tableau de bord lit le bean `Clock`**
  `OverdueBorrowingScheduler.markOverdueBorrowings`, `HoldExpirationScheduler.expireUncollectedHolds`, `DashboardServiceImpl` (`LocalDate.now(clock)`).
  Found: plan US-01, 2026-12-15. Affects: un test qui mocke `Clock` ne déplace pas les retards ni les expirations.

- **Le conteneur PostgreSQL de développement est en UTC, l'hôte et la JVM en Europe/Madrid ; seule la CI fixe `TZ` des deux côtés**
  `docker-compose.yml` (service `db`, pas de `TZ`), `.github/workflows/ci.yml` (`TZ: Europe/Madrid`).
  Found: plan US-01, 2026-12-15. Affects: `CURRENT_DATE` dans un script psql peut différer du « aujourd'hui » du backend entre minuit et 1 h/2 h ; un horodatage proche de minuit change de jour à la lecture.

- **En CI, tout script de `server/scripts/` a besoin de `BOOKSNAP_CONTAINER: ${{ job.services.postgres.id }}` sur son étape** — le conteneur ne s'appelle pas `booksnap-postgres`, et le contexte `job` n'est pas disponible dans le `env` du job
  `.github/workflows/ci.yml` (étape « Load the development fixtures »), `server/scripts/_lib.sh` (`CONTAINER`).
  Found: plan US-01, 2026-12-15. Affects: toute étape, et tout test du backend, qui appelle ces scripts en CI.

- **`psql -1 -f -` valide ce qu'il a reçu quand le producteur du tube échoue** — une fin de fichier n'est pas une erreur : la transaction unique se termine par `COMMIT`, et seul le code de sortie du tube (`pipefail`) signale l'échec
  `server/scripts/reset-dev-db.sh` (boucle `for … done | db_exec -q -1 … -f -`) ; reproduit par `(echo "CREATE TABLE t(x int);"; exit 1) | psql -1 -f -`, table validée.
  Found: review US-01, 2026-12-15. Affects: tout script qui assemble plusieurs fichiers SQL sur l'entrée de `db_exec -1` — vérifier les fichiers avant d'ouvrir le tube.

- **Le helper `signIn` des tests de bout en bout clique `getByRole('button', { name: 'Sign in' })` sans `exact` : la correspondance par sous-chaîne attrape aussi « Sign in as Administrator » / « Sign in as Librarian » dès que l'encadré des comptes de démo est affiché** — erreur de mode strict sur tout écran de connexion en mode démo
  `web/test/e2e/support/sign-in.js` (`signIn`).
  Found: plan US-02, 2026-12-16. Affects: toute spec de bout en bout qui se connecte par le formulaire sur l'instance en mode démo (US-03, US-04).

- **L'application n'affiche nulle part le rôle de l'utilisateur connecté : la navigation montre son nom seul ; le rôle ne se voit qu'aux entrées présentes (« Users » pour l'administrateur) et dans la colonne rôle de la liste Users**
  `web/src/booksnap-app.js` (`_renderSession`, `nav span.user-name`).
  Found: plan US-02, 2026-12-16. Affects: un scénario qui dit « présenté comme bibliothécaire » ou « toujours bibliothécaire » (US-03) — l'observer par la navigation ou la liste Users, pas par un libellé de rôle.

- **Un backend lancé à la main sur un autre port que celui de `.env`, derrière un Vite sur un autre port que `:5000`, refuse toute écriture — connexion comprise — par un 403 « Invalid CORS request » : le proxy Vite transmet l'`Origin` du navigateur, que `CORS_ALLOWED_ORIGINS` ne liste pas.** Le lancer avec `--booksnap.cors.allowed-origins=` (vide : CORS désactivé), comme `run-e2e-backend.sh`
  `server/.env` (`CORS_ALLOWED_ORIGINS`), `server/scripts/run-e2e-backend.sh` (`--booksnap.cors.allowed-origins=`).
  Found: build US-02, 2026-12-16. Affects: toute vérification manuelle du mode démo (US-03, US-04) sur un backend démo à côté de celui de l'IDE sur `:8080`.

- **Outre le helper `signIn`, cinq specs de bout en bout cliquent « Sign in » dans leurs propres aides, sans `exact`** — sans effet sur l'instance habituelle (`:5180`), erreur de mode strict sur l'instance en mode démo (`:5181`), où « Sign in as … » correspond aussi
  `web/test/e2e/change-role.spec.js` (`attemptSignIn`), `create-account.spec.js:137`, `deactivate-account.spec.js:148`, `delete-account.spec.js:182`, `edit-account.spec.js:94`.
  Found: review US-02, 2026-12-16. Affects: une spec du mode démo (US-03) qui reprend ces aides pour tenter une connexion.

- **Quatre tests standalone construisent les contrôleurs de comptes à la main** — toute dépendance ajoutée au constructeur de `UserController` ou d'`AuthController` les empêche de compiler
  `server/src/test/java/net/booksnap/domain/user/api/UserControllerUpdateTest.java`, `UserControllerRoleTest.java`, `UserControllerDeactivationTest.java` (`new UserController(...)` dans `setUp`), `domain/auth/api/AuthControllerChangePasswordTest.java` (`new AuthController(...)`).
  Found: plan US-03, 2026-12-16. Affects: toute story qui fait passer une nouvelle règle par ces contrôleurs.

- **`booksnap_e2e_demo` est partagée par toutes les specs du mode démo, et chaque « Sign in as Librarian » pose `last_login` sur Demo Librarian : « Delete » n'est alors plus proposé sur sa ligne, et l'API refuse sa suppression en 409** — un test qui a besoin d'un compte de démo « jamais connecté » remet `last_login` à `NULL` lui-même
  `web/test/e2e/demo-sign-in.spec.js` (connexions par bouton), `UserRepository.findUsedIds` (`u.last_login IS NOT NULL`).
  Found: plan US-03, 2026-12-16. Affects: toute spec de bout en bout du mode démo qui touche à la suppression ou à l'état des comptes de démo.

- **`with(user(...))` (spring-security-test) laisse un `TestSecurityContextRepository` autour du `SecurityContextRepository` de la chaîne de filtres du contexte Spring où il a tourné : toute classe de test suivante qui partage ce contexte voit ensuite une session créée sur ses requêtes** — un test qui affirme « pas de session » échoue selon l'ordre d'exécution
  `server/src/test/java/net/booksnap/domain/demo/api/DemoModeControllerTest.java` (`opensNoSessionAndNeedsNoCsrfToken`, désormais `@DirtiesContext(BEFORE_CLASS)`) ; reproduit par `-Dtest='LoanTest,DemoModeControllerTest'`.
  Found: build US-03, 2026-12-16. Affects: tout test qui affirme l'absence de session ou de cookie `JSESSIONID` dans le contexte par défaut.

- **`GET /api/v1/auth/me` renvoie le principal de la session, figé à la connexion : le nom affiché dans la navigation ne suit pas un changement de nom en base tant que l'utilisateur ne s'est pas reconnecté** (un changement de nom ne ferme pas les sessions ; seul un changement d'email le fait)
  `server/src/main/java/net/booksnap/domain/auth/api/AuthController.java` (`me` → `toResponse(authenticatedUser)`), `domain/auth/service/AuthenticatedUser.java` (champs `final`), `UserController.updateUser` (`invalidateAllOf` seulement si `emailChanged()`).
  Found: review US-03, 2026-12-16. Affects: tout test qui veut prouver qu'un nom n'a pas changé, ou qu'il a changé : le lire en base ou dans la liste Users, pas dans `nav span.user-name`.

- **Corriger l'ISBN dans `book-form-bks` est ignoré quand le livre d'origine (ISBN lookup ou livre modifié) avait déjà un ISBN de même longueur : `_handleSubmit` recopie `book.identifiers.isbn_10[0]` / `isbn_13[0]`, et `mapBookFormData` n'écrase `isbn10` / `isbn13` que s'ils sont vides** — le livre reste enregistré sous l'ancien ISBN, et `BookServiceImpl.followCover` n'est jamais atteint depuis l'interface
  `web/src/features/book/book-form-bks/book-form-bks.js` (`_handleSubmit`), `web/src/utils/formDataMapper.js` (« Only override isbn13 if not already set »).
  Found: plan US-06, 2026-12-16. Affects: tout scénario qui change l'ISBN d'un livre par le formulaire (US-06 « un ISBN corrigé… », US-04 « la couverture suit toujours un changement d'ISBN »), tant que ce n'est pas corrigé.

- **`ApiAuthorizationMatrixTest` appelle réellement chaque endpoint avec chaque rôle autorisé : un endpoint qui contacte un service extérieur le contacte depuis la suite de tests**, sauf si la configuration de test le détourne
  `server/src/test/java/net/booksnap/config/ApiAuthorizationMatrixTest.java` (`enforcesThePermissionMatrix`, Javadoc « an allowed request … ends in a harmless 400 or 404 »).
  Found: plan US-06, 2026-12-16. Affects: tout endpoint qui appelle Open Library ou un autre service réseau.

- **Une contrainte Bean Validation sur un `@PathVariable` ou un `@RequestParam` (contrôleurs `@Validated`) lève `ConstraintViolationException`, qu'aucun handler ne traite : 500 « Internal server error », pas 400**
  `server/src/main/java/net/booksnap/exception/GlobalExceptionHandler.java` (seul `MethodArgumentNotValidException` est traité, pour les corps `@Valid`).
  Found: plan US-06, 2026-12-16. Affects: tout nouveau paramètre validé par annotation — valider dans le code et lever `BadRequestException`.

- **La création d'un livre refuse un titre déjà présent, pas seulement un ISBN (409 « Book already in store »)** — dans la base partagée `booksnap_e2e`, deux tests qui créent le même titre se gênent
  `server/src/main/java/net/booksnap/domain/book/service/BookServiceImpl.java` (`checkIfBookAlreadyExists`, `findByTitleIgnoreCaseAndDeletedAtIsNull`).
  Found: plan US-06, 2026-12-16. Affects: toute spec de bout en bout qui ajoute un livre par l'écran (titres uniques, `uniqueTitle`).

- **Le champ Author du formulaire refuse les chiffres (`pattern="^[A-Za-zÀ-ſ\s.,'\(\)\-]{1,500}$"`) : un suffixe aléatoire hexadécimal dans un nom d'auteur laisse « Submit » désactivé**
  `web/src/features/book/book-form-bks/book-form-bks.js` (`#authors`).
  Found: plan US-06, 2026-12-16. Affects: tout test de bout en bout qui remplit le formulaire d'un livre avec des valeurs générées.

- **En modification, « Update Book » reste désactivé tant qu'aucun champ du formulaire n'a reçu de saisie : le bouton lit la validité du formulaire au rendu, avant que `updated()` n'ait posé `#type` ; choisir seulement une nouvelle couverture ne le réactive pas** — existait avant US-06 (même comportement sur un livre du jeu de démo)
  `web/src/features/book/book-form-bks/book-form-bks.js` (`?disabled=${!this._isFormValid()}`, `updated` qui pose `#type`, `requestUpdate` seulement sur `@input`).
  Found: build US-06, 2026-12-16. Affects: toute vérification ou tout test qui change seulement la couverture d'un livre (US-04) — sans une saisie dans un champ, le livre ne s'enregistre pas.

- **Le vrai Open Library connaît `9780000000002` (« The three voices of poetry ») ; `9781111111111` lui est inconnu** — un ISBN « bidon » n'est pas forcément inconnu
  `curl 'https://openlibrary.org/api/books?bibkeys=ISBN:9780000000002&jscmd=data&format=json'`.
  Found: build US-06, 2026-12-16. Affects: toute vérification manuelle contre le vrai Open Library qui veut un ISBN inconnu.

- **Dans le harnais de bout en bout, « Open Library » est le faux sur `127.0.0.1:8190` : aucune URL que le serveur transmet au navigateur ne contient `openlibrary.org`, si bien qu'un filtre de requêtes sur ce nom d'hôte ne peut jamais échouer** — pour prouver que le navigateur ne contacte pas Open Library, filtrer aussi l'origine du faux (`OPEN_LIBRARY_STUB_PORT`)
  `web/test/e2e/support/harness.js` (`OPEN_LIBRARY_STUB_PORT`), `web/playwright.config.js` (`--booksnap.open-library.url`), `web/test/e2e/support/open-library-stub.js` (`coverUrls` → `http://127.0.0.1:8190/b/id/…`).
  Found: review US-06, 2026-12-16. Affects: tout test de bout en bout qui affirme que le navigateur ne parle pas à Open Library (US-04).

- **`./mvnw -q test` lancé pendant que le harnais de bout en bout démarre ses backends échoue par dizaines (« Unable to find a @SpringBootConfiguration », erreurs Mockito dans `setUp`) : `run-e2e-backend.sh` fait `./mvnw spring-boot:run` dans le même `server/`, qui recompile `server/target` sous les pieds de la suite** — relancée seule, la suite passe
  `server/scripts/run-e2e-backend.sh` (`exec ./mvnw -q spring-boot:run`) ; reproduit : 56 erreurs sur 87 tests en parallèle de `npm run test:e2e`, 408/408 seule.
  Found: review US-06, 2026-12-16. Affects: toute vérification qui lance la suite du backend et le bout en bout en même temps — les lancer l'un après l'autre.

- **La couverture Open Library est enregistrée par `CoverService.uploadCoverImage`, la même méthode que l'envoi d'un fichier : une règle posée dans le service vaut pour les deux chemins** — seul `CoverController.uploadCoverImage` (`POST /api/v1/covers`) ne voit que les fichiers choisis
  `server/src/main/java/net/booksnap/domain/openlibrary/service/OpenLibraryCoverImporter.java` (`importCover` → `coverService.uploadCoverImage`).
  Found: plan US-04, 2026-12-16. Affects: toute règle qui veut distinguer une couverture Open Library d'un fichier (mode démo, quota, modération).

- **`book-form-bks`, donc `cover-upload-bks`, sert à trois formulaires : Add Book (`add-book-view`, trois onglets), la modale « Update Book » et la modale « Add New Book » (bouton « New Book ») de `catalog-view`** — un changement du composant les touche tous les trois ; seul `add-book-view` écoute `cover-error`
  `web/src/views/catalog-view/catalog-view.js` (`_createModalTpl`, `_updateModalTpl`), `web/src/views/add-book-view/add-book-view.js`.
  Found: plan US-04, 2026-12-16. Affects: toute story qui change le formulaire d'un livre ou sa zone de couverture.

- **`cover-upload-bks` relit `/api/v1/demo-mode` à chaque connexion (chaque ouverture de formulaire, et de nouveau après le spinner du formulaire) ; un clic sur « Change Cover » avant la réponse ne fait rien** — un test de bout en bout qui clique dès que le bouton est visible échoue par intermittence (ni sélecteur, ni refus)
  `web/src/features/cover/cover-upload-bks/cover-upload-bks.js` (`_loadDemoMode`, `_handleUploadClick`), `web/test/e2e/covers.spec.js` (`waitForDemoModeKnown`).
  Found: build US-04, 2026-12-16. Affects: tout test qui clique « Change Cover » — attendre que le mode soit connu.

- **Contre le vrai Open Library, `covers.openlibrary.org` expire parfois sur la requête du serveur : l'ISBN lookup renvoie alors le livre sans aperçu de couverture** (`IsbnLookupService.coverPreview`, WARN « Cover preview … could not be fetched ») — relancer suffit
  `server/src/main/java/net/booksnap/domain/openlibrary/service/IsbnLookupService.java` (`coverPreview`), `OpenLibraryClient.fetchCover`.
  Found: build US-04, 2026-12-16. Affects: toute vérification manuelle d'un ISBN lookup contre le vrai Open Library.

- **`author.name` et `genre.name` sont `citext` sans limite de longueur sur toute base construite par Flyway (CI, `booksnap_e2e`, volume neuf), mais `varchar(255)` sur la base de développement `booksnap_db`, qui a dérivé alors que `V4` y est enregistrée** — un nom de 256 caractères y donne un 500 en local et un 201 ailleurs ; et sur `booksnap_db` la recherche de ces noms est sensible à la casse
  `server/src/main/resources/db/migration/V4__users_email_citext.sql` (`ALTER TABLE author ALTER COLUMN name TYPE public.citext`) ; `information_schema.columns` comparé entre `booksnap_db` et `booksnap_e2e`.
  Found: plan US-05, 2026-12-17. Affects: tout test ou toute vérification qui dépend du type ou de la longueur de ces colonnes — le résultat local diffère de la CI tant que `booksnap_db` n'est pas réparée.

- **Dans `book-form-bks`, seuls `#title`, `#authors`, `#isbn`, `#sectionName` (`@input`), `#libraryId` et `#type` (`@change`) provoquent un nouveau rendu : une saisie dans `#publisher`, `#genres`, `#publishingYear` ou `#numberOfPages` seule laisse « Update Book » désactivé** (le bouton lit la validité au rendu) — précise l'entrée du build US-06 sur ce bouton
  `web/src/features/book/book-form-bks/book-form-bks.js` (`?disabled=${!this._isFormValid()}`, gestionnaires `@input` / `@change`).
  Found: plan US-05, 2026-12-17. Affects: tout test ou toute vérification qui modifie un livre en ne changeant que l'un de ces champs.

- **Playwright respecte `maxlength` : `locator.fill()` comme `page.keyboard.insertText()` d'un texte plus long laissent la valeur coupée à la limite** — un test de `maxlength` peut remplir le champ avec `fill`
  Vérifié par un script jetable contre Chromium (`<input maxlength=255>`, 300 caractères → 255), 2026-12-17.
  Found: plan US-05, 2026-12-17. Affects: tout test de bout en bout d'un champ borné par `maxlength`.

- **`handleValidationExceptions` joint les messages de tous les `FieldError` par `"; "`, dans un ordre non garanti et sans dédoublonner : une contrainte sur les éléments d'une collection (`Set<@Size(...) String>`) produit un `FieldError` par élément fautif, donc le même message répété**
  `server/src/main/java/net/booksnap/exception/GlobalExceptionHandler.java` (`handleValidationExceptions`, `Collectors.joining("; ")`).
  Found: plan US-05, 2026-12-17. Affects: tout test qui compare `$.message` exactement — n'y mettre qu'une valeur fautive par requête.

- **Deux règles d'ISBN coexistent : un livre (`CreateBookRequest`, `UpdateBookRequest` : `@Size` 10 / 13) et, après US-05, l'envoi d'une couverture ne comptent que des caractères ; l'ISBN lookup et l'import Open Library exigent 10 ou 13 chiffres (`X` final permis), avec un autre message** — un livre enregistré avec un ISBN à tirets ou lettres ne peut pas importer sa couverture d'Open Library
  `server/src/main/java/net/booksnap/domain/openlibrary/Isbn.java` (`requireWellFormed`, « ISBN must be 10 or 13 digits »), `domain/cover/service/CoverServiceImpl.java` (`uploadCoverImage`).
  Found: plan US-05, 2026-12-17. Affects: toute story qui unifie la validation des ISBN ou réutilise l'un de ces messages.

- **`BadRequestException` préfixe tout message de « Bad request: » (dans son constructeur) : un refus qui doit afficher un message exact ne passe pas par elle** — d'où `InvalidCoverIsbnException` et son handler pour l'ISBN de couverture
  `server/src/main/java/net/booksnap/exception/common/BadRequestException.java` (`super("Bad request: " + message)`).
  Found: build US-05, 2026-12-17. Affects: toute story qui fixe le texte exact d'un 400 levé dans un service (US-07 : refus d'une recherche ou d'un paramètre trop long).

- **`CreateUserRequest` et `UpdateUserRequest` coupent `firstName`, `lastName`, `email`, `house` et `parentEmail` dans leur constructeur compact, que Jackson appelle avant la validation : une annotation de longueur sur ces champs juge la valeur après `trim`, jamais la valeur reçue**
  `server/src/main/java/net/booksnap/domain/user/api/dto/CreateUserRequest.java`, `UpdateUserRequest.java` (constructeurs compacts, `AccountFieldRules.trim` / `blankToNull`).
  Found: plan US-07, 2026-12-17. Affects: toute règle qui veut compter un texte de compte « tel que reçu ».

- **Une `IllegalArgumentException` qui sort d'une bibliothèque arrive à `handleIllegalArgumentException` : 400 avec son message brut, pas 500** — ainsi bcrypt au-delà de 72 octets répondait « password cannot be more than 72 bytes », à la connexion (via `ProviderManager`, qui ne l'enveloppe pas) comme au changement de mot de passe
  `server/src/main/java/net/booksnap/exception/GlobalExceptionHandler.java` (`handleIllegalArgumentException`, `ex.getMessage()`) ; essai direct de `BCryptPasswordEncoder.matches` / `encode` (spring-security-crypto 6.4.4) sur 73 octets.
  Found: plan US-07, 2026-12-17. Affects: tout appel de bibliothèque qui valide ses arguments par `IllegalArgumentException` — son message part au client tel quel.

- **`@Email` (Hibernate Validator) refuse une partie locale de plus de 64 caractères et une étiquette de domaine de plus de 63 (`EMAIL_DOMAIN_PATTERN` aussi)** — un email « valide » de 250 caractères et plus se construit `<64>@<63>.<63>.<…>`
  `server/src/main/java/net/booksnap/domain/user/api/dto/AccountFieldRules.java` (`EMAIL_DOMAIN_PATTERN`), `CreateUserRequest` (`@Email`).
  Found: plan US-07, 2026-12-17. Affects: tout test qui envoie un email long et compare `$.message` exactement — sinon « Enter a valid email address. » s'y joint.

- **`GET /api/v1/users` et la page Users sont réservés à l'administrateur ; seul `GET /api/v1/users/search` (recherche d'élève des modales) est ouvert au bibliothécaire**
  `server/src/main/java/net/booksnap/config/SecurityConfig.java` (`/api/v1/users/search` `hasAnyRole(LIBRARIAN, ADMIN)`, `/api/v1/users` `hasRole(ADMIN)`), `web/src/booksnap-app.js` (`/users`, `adminOnly: true`).
  Found: plan US-07, 2026-12-17. Affects: tout scénario ou test « en bibliothécaire » qui passe par la liste des comptes.

- **Hibernate Validator valide une méthode `getX()` d'un record comme la propriété `x` (même chemin que le composant `x`), mais jamais un accesseur de record `x()`, même redéfini** — c'est ce qui permet de juger un même champ sur deux valeurs : la valeur reçue par les contraintes du composant, une valeur dérivée par celles du getter ; Jackson désérialise toujours par le constructeur canonique
  Essai jetable sur le classpath de `server/` (Hibernate Validator 8.0.2, Jackson de Spring Boot 3.4.4), 2026-12-17 ; appliqué par US-07 à `CreateUserRequest` / `UpdateUserRequest` (`getEmail`, `getParentEmail`).
  Found: plan US-07, 2026-12-17. Affects: toute requête qui veut compter la longueur reçue d'un champ qu'elle nettoie, et tout lecteur de ces requêtes — `request.email()` y est la valeur brute, `getEmail()` la valeur à enregistrer.
