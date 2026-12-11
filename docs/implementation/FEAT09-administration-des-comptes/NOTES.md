# Administration des comptes — notes

- **La base e2e n'a aucun compte sans nom, et ses 9 comptes de fixture sont tous actifs.**
  Le backend e2e démarre sans administrateur d'amorçage, donc pas de `admin@admin.com` ;
  seuls Alice Martin (`admin`), Bob Johnson (`librarian`) et Clara Dupont ont un mot de passe.
  `server/scripts/run-e2e-backend.sh` (`--booksnap.bootstrap.admin.email=`), `server/sql/seed.sql`,
  `server/sql/e2e-accounts.sql`.
  Found: plan US-01, 2026-10-27. Affects: tout test e2e qui a besoin d'un compte sans nom,
  désactivé ou sans mot de passe doit le préparer lui-même avec `queryE2eDb`.

- **Les comptes créés par un test e2e restent dans `booksnap_e2e` jusqu'à la fin de l'exécution.**
  La base n'est reconstruite qu'au démarrage du harnais, et les tests tournent en série sur la
  même base. `web/playwright.config.js` (`workers: 1`), `server/scripts/run-e2e-backend.sh`
  (`recreate-e2e-db.sh`).
  Found: plan US-01, 2026-10-27. Affects: un test qui compte les lignes de « Users » ou suppose
  une position absolue casse dès que US-02 crée des comptes ; compter au moment du test, et
  nettoyer en `afterEach` ce qu'on insère ou modifie.

- **Dans la base de développement, Alice Martin est `user`, pas `admin`.**
  Les rôles des comptes de fixture ne sont posés que dans `booksnap_e2e`. Le compte admin de
  dev est `admin@admin.com`, sans prénom ni nom. `server/sql/e2e-accounts.sql`.
  Found: plan US-01, 2026-10-27. Affects: les tests d'intégration back, qui tournent sur la
  base de dev, ne doivent pas supposer les rôles des comptes de fixture.

- **`pagination-bks` affiche « Showing 1 to 0 of 0 results » sur une liste vide.**
  `web/src/components/pagination-bks/pagination-bks.js` (`render`, `start` calculé sans test
  de `totalElements`).
  Found: plan US-01, 2026-10-27. Affects: toute liste qui l'utilise doit le masquer quand elle
  est vide.

- **Un paramètre de requête enum inconnu répondait `500`.**
  `MethodArgumentTypeMismatchException` n'avait pas de handler et tombait dans
  `GlobalExceptionHandler.handleGeneralException`. Le plan US-01 ajoute ce handler (`400`).
  Found: plan US-01, 2026-10-27. Affects: si le handler n'est pas là, `?role=` ou `?status=`
  inconnu sur `/users`, `/holds`, `/borrowings` répond `500`.

- **`holds.spec.js` laisse cinq comptes actifs « Holder » dans `booksnap_e2e` après son exécution.**
  `web/test/e2e/holds.spec.js` (`INSERT INTO users … 'Holder'`, ligne 34), jamais supprimés ; les specs
  jouent dans l'ordre alphabétique, donc `users-view.spec.js` voit 15 comptes actifs et non 9.
  Found: build US-01, 2026-10-28. Affects: sur 10 lignes par page, Alice Martin et Daniel Smith passent en
  page 2 ; un test de la vue « Users » ne peut pas supposer qu'un compte est en page 1 (chercher par
  email, ou parcourir les pages).

- **La colonne du sexe s'appelle `genre`, et c'est du `text` libre.**
  `\d users` ; `server/sql/seed.sql` (`genre` : `female`, `male`). L'API et le Java l'appellent
  `sex` depuis US-02 (`@Column(name = "genre")`), et l'entité le garde en `String`.
  Found: plan US-02, 2026-10-28. Affects: US-03 et l'import iSAMS — une enum dans l'entité ferait
  répondre `500` à toute la liste « Users » dès qu'une valeur hors liste est en base.

- **`User.email` porte `@Email` (Hibernate Validator) en plus du domaine `email`, et les deux règles
  diffèrent.** Le domaine accepte `a..b@x.com` que `@Email` refuse ; `@Email` accepte des caractères
  non ASCII que le domaine refuse. `server/src/main/java/net/booksnap/domain/user/User.java` (`email`),
  `\dD email`.
  Found: plan US-02, 2026-10-28. Affects: toute écriture d'email (US-03) doit valider l'intersection
  des deux sur la requête, sinon une adresse refusée à la persistance répond `500`.

- **`signIn` des tests e2e tape toujours `E2E_PASSWORD`.**
  `web/test/e2e/support/sign-in.js`.
  Found: plan US-02, 2026-10-28. Affects: un test qui se connecte avec un mot de passe temporaire ou
  changé (US-02, US-04, US-06) remplit lui-même `#email`, `#password` et clique « Sign in ».

- **`npm run lint` échoue déjà sur l'étape Prettier pour 11 fichiers, dont `web/src/booksnap-app.js`.**
  Le fichier de `HEAD` échoue lui aussi (`prettier --check`), et les 9 erreurs ESLint sont dans
  d'autres fichiers (`class-methods-use-this`, `lit/attribute-value-entities`,
  `import/no-extraneous-dependencies`). `web/package.json` (script `lint`).
  Found: review US-01, 2026-10-28. Affects: un `prettier --write` sur `booksnap-app.js` mêle une
  réécriture de mise en forme au diff de la story ; juger le lint sur les fichiers de la story, pas sur
  le code de sortie.

- **Un build ou un `./mvnw` lancé dans `server/` pendant `npm run test:e2e` coupe le backend e2e.**
  `spring-boot-devtools` (`server/pom.xml`) redémarre l'application quand `server/target/classes`
  est réécrit, et `run-e2e-backend.sh` lance `spring-boot:run` depuis ce même arbre ; pendant le
  redémarrage le proxy Vite répond `ECONNREFUSED 127.0.0.1:8180` et les tests en cours échouent à la
  connexion (`waitForURL`) ou sur un sélecteur absent. Au démarrage, un test qui ne compile pas dans
  `src/test` fait sortir le serveur web avec `Process from config.webServer was not able to start`.
  Found: build US-01, 2026-10-28 (3 échecs sur 96 coïncidant avec les écritures d'une autre session
  dans `server/src/test` ; le redémarrage lui-même n'a pas été observé dans les logs).
  Affects: ne pas lancer la suite e2e pendant qu'un autre agent ou l'IDE construit le même arbre ;
  deux stories construites en parallèle dans un seul répertoire de travail se gênent.

- **`input[name="student-search"]` désigne deux champs sur la page du catalogue : celui de `loan-modal-bks` et celui de `hold-modal-bks`.**
  `web/src/features/borrowing/loan-modal-bks/loan-modal-bks.js:170`, `web/src/features/hold/hold-modal-bks/hold-modal-bks.js:89`.
  Found: build US-02, 2026-10-28. Affects: un test e2e qui remplit ce champ échoue en mode strict de Playwright ;
  viser le placeholder (`getByPlaceholder('Search a student...')` pour le prêt). La modale de prêt s'ouvre d'abord sur
  « Do you want to make a loan? » : cliquer « Yes » avant de chercher.


- **Après l'expiration d'une session, un rechargement de page mène à l'écran de connexion sans « Your session has expired… ».**
  Le `401` de `/auth/me` est exempté (`SELF_REPORTING_PATHS`) et lu comme « pas connecté » ; seul un `401` sur un autre appel
  déclenche `SESSION_EXPIRED_EVENT`. `web/src/api/http.js` (`announceRefusal`).
  Found: plan US-03, 2026-10-28. Affects: les tests e2e « à sa prochaine action » (US-03, US-04, US-05) doivent naviguer dans
  l'application (un lien qui charge des données), pas appeler `page.reload()`.

- **Les comptes du personnel des fixtures portent des données d'élève.** Bob Johnson a `ks_3` / `Velazquez`, Alice Martin
  `ks_2` / `Goya`, avec sexe et email parent. `server/sql/seed.sql` (lignes 9-10), `server/sql/e2e-accounts.sql` (rôles).
  Found: plan US-03, 2026-10-28. Affects: US-03 (les champs d'élève d'un membre du personnel sont ignorés, donc conservés) ;
  US-04 (« Bob Johnson, sans key stage » doit être préparé avec `queryE2eDb`).

- **Les tests e2e de « Users » affirment la liste exacte des colonnes et des cellules d'une ligne.**
  `web/test/e2e/users-view.spec.js` (`columnheader` → `toHaveText([...])`), `web/test/e2e/create-account.spec.js`
  (`row.locator('td')` → `toHaveText([...])`).
  Found: plan US-03, 2026-10-28. Affects: toute colonne ajoutée à la table (US-03 ajoute « Actions ») change ces deux tests.

- **Les emails de `ACCOUNTS` sont écrits en dur dans les helpers e2e.** `web/test/e2e/support/accounts.js`, `signIn`.
  Found: plan US-03, 2026-10-28. Affects: un test qui change l'email d'Alice, Bob ou Clara doit le restaurer en `afterEach`,
  par id ; sinon tous les tests suivants qui se connectent avec ce compte échouent.

- **`users.first_name` et `users.last_name` sont `varchar(255)`, et `CreateUserRequest` n'a aucun `@Size` : un nom de plus de 255 caractères répond `500`.**
  `\d users` ; `server/src/main/java/net/booksnap/domain/user/api/dto/CreateUserRequest.java` ; le modèle est
  `LibraryNameRequest` (`@Size(max = 255)`, trim dans le constructeur compact).
  Found: review US-02, 2026-10-28 (300 caractères dans `firstName` : `500` « Internal server error »).
  Affects: US-03 (modifier un compte) écrit les mêmes colonnes ; la requête de modification doit porter la même limite.

- **`@Email` (Hibernate Validator 8) refuse aussi une partie locale de plus de 64 caractères et un domaine très long, que le domaine `email` de la base et `EMAIL_PATTERN` de la modale acceptent.**
  `web/src/features/user/account-modal-bks/account-modal-bks.js` (`EMAIL_PATTERN`) ; `EmailValidator` de
  `hibernate-validator-8.0.2.Final` (`a`×65 + `@x.com` → refusé, `a`×64 → accepté ; un domaine de 259 caractères en labels de 63 → refusé).
  Found: review US-02, 2026-10-28 (round 2). Affects: US-03 — si la modale de modification reprend `EMAIL_PATTERN`, une telle adresse passe
  le contrôle du client et le serveur répond `400` « Enter a valid email address. » que la modale affiche comme « The account could not be created. ».

- **Le tableau de « Users » ne doit pas porter `overflow: hidden` : il rogne le menu de la dernière ligne.**
  `web/src/views/users-view/users-view-styles.js` (`table`) ; `dropdown-bks` est en `position: absolute; top: 100%`.
  Les coins arrondis se font sur les cellules (`thead th`, `tbody tr:last-child td`).
  Found: build US-03, 2026-10-28 (capture : seul le haut de « Edit » restait visible sur la dernière ligne ; un test e2e qui
  cherche un compte voit une seule ligne et ne le détecte pas). Affects: US-04, US-05, US-06 ajoutent des entrées à ce menu ;
  le remettre en `overflow: hidden` les rend de nouveau inaccessibles sur la dernière ligne.

- **`@MockitoSpyBean UserRepository` ne peut pas appeler la vraie `findById` : `callRealMethod()` lève « Cannot call abstract real method ».**
  `server/src/test/java/net/booksnap/domain/user/api/UserUpdateRaceTest.java` (le stub de `findById` charge l'entité par
  `entityManager.find(User.class, id)`, écrit en `JdbcTemplate`, puis renvoie l'entité périmée).
  Found: build US-03, 2026-10-28. Affects: tout test de concurrence de US-04 (rôle, key stage) ou US-05 (`is_active`) qui veut une
  entité périmée ; sans `@DynamicUpdate` sur `User`, ce test échoue (`last_login` revient à `null`), c'est ce qui le rend utile.

- **Les journaux de `npm run test:e2e` portent « Element account-modal-bks scheduled an update … after an update completed » à chaque chargement de « Users » ; ce n'est pas un défaut de US-03.**
  `web/src/features/user/account-modal-bks/account-modal-bks.js` (`updated` appelle `_resetState()` au premier rendu, où `open` passe de
  `undefined` à `false`) ; le même code est dans `HEAD`. Lu dans le code, non bissecté.
  Found: review US-03, 2026-10-28. Affects: inutile de chercher cet avertissement Lit en déboguant une vue qui monte la modale (US-04, US-05, US-06).

- **Les règles « Users » de `SecurityConfig` ne couvrent qu'un segment après `/users/` : un endpoint `/api/v1/users/{id}/…` sans règle à lui tombe dans `anyRequest().authenticated()`, ouvert à tout compte connecté. `DELETE /api/v1/users/*` n'a pas de règle non plus.**
  `server/src/main/java/net/booksnap/config/SecurityConfig.java` (`authorize`, bloc `--- Users ---` : `PUT /api/v1/users/*`).
  Found: plan US-04, 2026-11-01. Affects: US-04 (`PUT …/role`), US-05 (`POST …/deactivate`, `…/reactivate`, la lecture des comptes à
  annoncer), US-06 (`DELETE /users/{id}`) : sans leur ligne, un élève passe, et seule la ligne ajoutée à `ApiAuthorizationMatrixTest` le voit.

- **Sous MockMvc, `user("…").roles(…)` installe un `User` de Spring, et `@AuthenticationPrincipal AuthenticatedUser` se résout alors en `null`.**
  `server/src/test/java/net/booksnap/config/ApiAuthorizationMatrixTest.java` (`call` + `user("test@booksnap.net")`),
  `server/src/test/java/net/booksnap/domain/user/api/UserTest.java` (`admin()`) ; le modèle d'un vrai principal est
  `AuthControllerChangePasswordTest.principal` (`new AuthenticatedUser(user, "$2a$10$irrelevant")`).
  Found: plan US-04, 2026-11-01. Affects: le refus « jamais sur son propre compte » de US-04, US-05 et US-06 doit tolérer un principal `null`
  (sinon la matrice et `UserTest` répondent `500`), et son test doit passer `user(new AuthenticatedUser(…))` avec l'id du compte visé.

- **Lancer le backend e2e à la main (`run-e2e-backend.sh`) ne charge pas les comptes e2e : toute connexion répond « Bad credentials ».**
  Les rôles et mots de passe viennent de `global-setup.js` (`load-dev-fixtures.sh`, puis `load-e2e-accounts.sh` avec `BOOKSNAP_E2E_PASSWORD`), que seul
  Playwright exécute ; le backend démarre sur une base vide de comptes (« No admin account exists… »).
  Found: build US-04, 2026-11-01. Affects: la vérification de bout en bout de US-05 et US-06, quand on la joue avec un script Playwright jetable
  sur `:5180` : lancer `node -e "import('./test/e2e/support/global-setup.js').then(m => m.default())"` depuis `web/` une fois le backend prêt.

- **Un `vite --port 5180` lancé à la main (`--strictPort`) empêche `npm run test:e2e` de démarrer.**
  `web/playwright.config.js` (`reuseExistingServer: false`) et `web/test/e2e/support/harness.js` (`FRONTEND_PORT = 5180`, `BACKEND_PORT = 8180` en dur) ;
  le message est `Process from config.webServer was not able to start`, sans nommer le port.
  Found: build US-04, 2026-11-01. Affects: avant tout `npm run test:e2e`, vérifier `ss -ltnp | grep -E ':(5180|8180)'` ; ne pas tuer le processus
  d'un autre sans demander.

- **`UserResponse.from(user, hasPassword)` n'a plus de forme à un argument ; `UserServiceImpl.toResponse(user)` calcule `hasPassword` pour un compte,
  `findUserIdsWithProvider` pour une page.**
  `server/src/main/java/net/booksnap/domain/user/service/UserServiceImpl.java`, `AuthIdentityRepository` (`existsByUserIdAndProvider`).
  Found: build US-04, 2026-11-01. Affects: US-05 (`deactivate` / `reactivate` renvoient un compte) : passer par `toResponse`, sans quoi `hasPassword` serait
  faux ; une nouvelle liste de comptes doit grouper la requête comme `getUsers`, pas la faire par ligne.

- **`archive-view.spec.js` laisse deux emprunts `borrowed` de Clara Dupont dans `booksnap_e2e`, et il passe avant les specs de « Users ».**
  `web/test/e2e/archive-view.spec.js` (`borrow(admin, second.copyId)` l. 349, `borrow(admin, created.copyId)` l. 487, jamais rendus ;
  `borrow` prête à `clara()`, `web/test/e2e/support/lifecycle-fixtures.js`).
  Found: plan US-05, 2026-12-10. Affects: tout test e2e qui suppose Clara sans emprunt en cours (désactivation US-05) doit clore ses
  emprunts `borrowed`/`overdue` en `beforeEach`.

- **Insérer un `borrowing` ou un `hold` ne verrouille la ligne `users` qu'en `FOR KEY SHARE` (clé étrangère), ce qui ne bloque pas une mise à jour de `is_active`.**
  `BorrowingServiceImpl.createBorrowing`, `HoldServiceImpl.createHold` (lecture de l'élève par `userRepository.findById`, sans verrou) ;
  `\d borrowing`, `\d hold` (`…_user_id_fkey`).
  Found: plan US-05, 2026-12-10. Affects: toute règle « refuser un prêt ou une réservation selon l'état du compte » (désactivation US-05,
  suspension datée `suspended_until`) : sans `FOR SHARE` explicite sur le compte, un prêt et un changement d'état simultanés valident tous les deux.

- **Un `@Lock` posé sur une requête dérivée qui passe par une association (`HoldRepository.findByUserIdAndStatusInOrderByCreatedDateAsc`) est appliqué par Hibernate en « follow-on locking » : `SELECT` sans verrou (avec `left join users`), puis un `select id from hold where id=? for update` par ligne. Les entités gardent l'état lu avant le verrou.**
  Journal de `./mvnw -q test` (requête des réservations du compte sans `for …`, suivie de `select id from hold where id=? for update`) ; à comparer avec `UserRepository.findByIdForUpdate` (`@Query` sans jointure → `for no key update` dans la requête). `Hold` n'a pas `@DynamicUpdate` : enregistrer une `Hold` périmée réécrit aussi `copy_id`, `start_date`, `end_date`.
  Found: review US-05, 2026-12-10. Affects: tout verrou pessimiste sur `hold` (ou une autre entité) censé faire relire une ligne modifiée en concurrence : écrire la requête en `@Query` sans jointure et vérifier le SQL émis, ou relire les entités après le verrou.

- **`@Lock(PESSIMISTIC_WRITE)` donne `for no key update` sur PostgreSQL, qui ne bloque pas le `FOR KEY SHARE` d'une clé étrangère : un `INSERT INTO borrowing` passe pendant qu'on tient ce verrou sur `users`.**
  `PostgreSQLSqlAstTranslator.getForUpdate` (`hibernate-core-6.6.11.Final`, chaîne `" for no key update"`) ; `UserRepository.findByIdForUpdate` ; `\d users` (`borrowing_user_id_fkey … ON DELETE CASCADE`).
  Found: plan US-06, 2026-12-10. Affects: supprimer une ligne `users` après un contrôle « aucun emprunt » : sans un `SELECT … FOR UPDATE` natif, un emprunt inséré hors de `findByIdForShare` entre le contrôle et le `DELETE` est effacé par la cascade, sans erreur.

- **`notification` n'a aucune entité JPA et aucun code ne l'écrit ; la lire demande du SQL natif.**
  Aucune classe `Notification` dans `server/src/main/java` ; `HoldServiceImpl` (`TODO: notify the user (hold_ready) once NotificationService exists`).
  Found: plan US-06, 2026-12-10. Affects: toute règle qui dépend des notifications d'un compte (compte jamais servi US-06) ; un test qui en a besoin l'insère en SQL (`type` de l'enum `notification_type`, p. ex. `hold_ready`).

- **Dans une `booksnap_e2e` neuve, Frank Brown, Grace Taylor, Henry Anderson et Isla Thomas n'ont ni connexion, ni emprunt, ni réservation, ni notification : ce sont des comptes jamais servis, supprimables.**
  `server/sql/seed.sql` (aucun `borrowing`, `hold`, `notification`, `last_login`) ; requête sur `booksnap_e2e` après une exécution, 2026-12-10.
  Found: plan US-06, 2026-12-10. Affects: un test e2e qui supprime un compte de fixture casse les specs qui passent après lui ; ne supprimer que les comptes créés par le test.

- **Dans une exécution complète de `npm run test:e2e`, Clara Dupont et Bob Johnson ont déjà servi bien avant les specs de « Users » : `last_login` renseigné pour les deux, et Clara cumule des dizaines d'emprunts (dont beaucoup en cours) et des réservations ; Daniel Smith n'a rien.**
  Requête sur `booksnap_e2e` après la suite du 2026-12-10 (Clara : 28 emprunts, 15 `borrowed`/`overdue`, 3 réservations ; Bob : 0 emprunt) ; `signIn` met `last_login` à jour (`AuthController.recordLastLogin`).
  Found: review US-06, 2026-12-10. Affects: un test e2e qui veut prouver qu'*une* donnée précise rend Clara ou Bob « déjà servi » ne l'isole pas ; prendre un compte créé par le test (ou Daniel), et garder la preuve par raison au niveau back.
