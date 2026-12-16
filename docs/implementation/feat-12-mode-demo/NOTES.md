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
