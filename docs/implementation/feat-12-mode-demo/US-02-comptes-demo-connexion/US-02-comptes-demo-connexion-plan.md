# US-02 — Plan d'implémentation

[← Spec](US-02-comptes-demo-connexion-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin à travers le
> code tel qu'il était le 16/12/2026 et pourra être supprimé une fois la story livrée.

## État des lieux

- **Rien du mode démo n'existe.** Aucune propriété `booksnap.demo.*`, aucun endpoint,
  rien dans le front. Le jeu de démo (US-01) crée bien les deux comptes
  (`server/sql/demo.sql:66-76` : « Demo Administrator » / `admin@example.com` /
  `booksnap-admin`, « Demo Librarian » / `librarian@example.com` / `booksnap-librarian`).
- **Configuration** : le projet lit toutes ses propriétés par `@Value`
  (`SecurityConfig`, `AdminBootstrapRunner`, `CoverServiceImpl`) ; aucun
  `@ConfigurationProperties`. Spring Boot 3.4.4.
- **Matrice** : `SecurityConfig.authorize` ouvre sans session `/api/v1/auth/csrf`,
  `/login`, `/logout` et le health ; `anyRequest().authenticated()` ferme le reste.
  `ApiAuthorizationMatrixTest.leavesTheSignInPathOpen` vérifie les chemins ouverts.
- **Connexion front** : `LoginView._handleSubmit` (`web/src/views/login-view/login-view.js`)
  fait tout — lecture du formulaire, `login()`, `setAuthenticatedUser`, `Router.go`,
  traduction de l'erreur par `_messageFor`. Rien n'est réutilisable tel quel par un
  bouton : il faut en extraire la partie « se connecter avec email + mot de passe ».
- **`apiFetch`** (`web/src/api/http.js`) annonce tout 401 comme une expiration de
  session, sauf pour `SELF_REPORTING_PATHS` (`/auth/me`, `/login`, `/logout`). Un GET
  `permitAll` ne répond 401 que dans un cas : une session marquée expirée, que
  `RestExpiredSessionStrategy` refuse quelle que soit la règle de la matrice.
- **Harnais de bout en bout** : un backend (`:8180`, `run-e2e-backend.sh`, base
  `booksnap_e2e`) et un Vite (`:5180`) déclarés dans `web/playwright.config.js` ;
  `global-setup.js` charge `seed.sql` + comptes e2e. Aucun compte de démo dans cette
  base. Playwright démarre ses `webServer` en série, chacun attendant son `url`
  (`createPluginSetupTasks`, tâches exécutées une à une), puis lance `globalSetup`.
- **Helper `signIn`** (`web/test/e2e/support/sign-in.js`) clique
  `getByRole('button', { name: 'Sign in' })` sans `exact` : la correspondance par
  sous-chaîne attrape aussi « Sign in as Administrator » dès que l'encadré est affiché.
- **Le rôle n'est affiché nulle part** : la navigation montre le nom
  (`nav span.user-name`, `BooksnapApp._renderSession`) ; le rôle ne se voit qu'aux
  entrées présentes (« Users » pour l'administrateur).

---

## Choix de conception

- **Les tests de bout en bout du mode démo tournent sur une seconde instance du
  harnais** : un backend `:8181` lancé avec `--booksnap.demo.enabled=true` sur sa propre
  base jetable `booksnap_e2e_demo`, chargée avec le **jeu de démo**
  (`reset-dev-db.sh --database booksnap_e2e_demo --yes`), et un Vite `:5181` qui le sert.
  Les specs existantes restent sur `:8180`/`:5180`, sans mode démo, sans changement.
  Rejetés : (a) passer l'unique backend du harnais en mode démo — US-04 y cacherait
  « Change Cover » pour toutes les specs, et les scénarios « hors mode démo » d'US-02 et
  d'US-04 n'auraient plus de backend où tourner ; (b) simuler `GET /api/v1/demo-mode`
  avec `page.route` — le critère exige un backend en mode démo, et le bouton doit se
  connecter pour de vrai ; (c) ajouter les comptes de démo à `booksnap_e2e` — base
  partagée par toutes les specs (listes d'utilisateurs), et US-03 a besoin des deux
  autres bibliothécaires du jeu de démo. Coût : chaque `npm run test:e2e`, même sur un
  seul fichier, démarre une JVM et un Vite de plus (de l'ordre de 20 à 40 s, et la
  mémoire d'un second backend). Revenir en arrière : retirer deux `webServer` et les
  specs qui s'en servent. Stories suivantes : US-03 et US-04 s'y branchent telles quelles
  (US-03 sur les autres bibliothécaires du jeu de démo, US-04 avec son scénario « hors
  mode démo » sur `:5180`). La décision de la feature « les tests de bout en bout gardent
  `seed.sql` » reste vraie pour les specs existantes ; les specs du mode démo, elles,
  tournent sur le jeu de démo, celui de la démo réelle.

- **Les comptes de démo sont une liste `booksnap.demo.accounts[n].role|email|password`
  liée par un `@ConfigurationProperties`**, alors que le projet lit tout par `@Value`.
  Rejeté : des clés fixes par rôle (`booksnap.demo.admin.email`, …) à la manière de
  `booksnap.bootstrap.admin.*` — conformes au motif, mais le rôle n'y est plus
  configurable, ce que demande le critère 3. Ces noms de propriété deviennent le contrat
  de déploiement que feat-13 renseignera (variables `BOOKSNAP_DEMO_ACCOUNTS_0_EMAIL`, …).
  Piège assumé : Spring Boot remplace une liste **entière** quand une source plus
  prioritaire en fournit un élément ; surcharger un seul champ d'un compte par
  l'environnement efface les autres comptes. Le commentaire de `application.properties`
  le dit. Revenir en arrière : renommer des propriétés avant que feat-13 les utilise, peu
  coûteux aujourd'hui. Stories suivantes : US-03 lit les emails de ce même bean
  (`DemoProperties`) pour reconnaître un compte de démo.

---

## Carte des tests

Section autonome : le rédacteur des tests la lit seule, sans les étapes.

**Contrat de l'endpoint** : `GET /api/v1/demo-mode`, sans session, sans jeton CSRF.
Corps JSON :

- mode désactivé : `{"enabled": false, "accounts": []}` ;
- mode activé (configuration par défaut) :
  `{"enabled": true, "accounts": [{"role": "admin", "email": "admin@example.com", "password": "booksnap-admin"}, {"role": "librarian", "email": "librarian@example.com", "password": "booksnap-librarian"}]}`,
  dans cet ordre.

**Écran de connexion, en mode démo** : sous le formulaire (et sous le message d'erreur
éventuel), une `<section>` de rôle `region` nommée « Demo accounts » par son titre
`<h2>Demo accounts</h2>`, qui contient une liste (`<ul>`) d'un `<li>` par compte. Chaque
`<li>` affiche le libellé (« Administrator » ou « Librarian »), l'email, le mot de passe
et un `button-bks` « Sign in as Administrator » / « Sign in as Librarian ». Hors mode
démo, la section n'est pas rendue. Le message d'erreur de connexion est
`login-view p.message.error[role=alert]`.

**Harnais** : `web/test/e2e/support/harness.js` exporte en plus
`DEMO_E2E_DATABASE = 'booksnap_e2e_demo'`, `DEMO_BACKEND_PORT = 8181`,
`DEMO_FRONTEND_PORT = 5181`. Le Vite `http://127.0.0.1:5181` sert l'application contre le
backend en mode démo, dont la base contient le jeu de démo complet ;
`http://127.0.0.1:5180` (le `baseURL` par défaut) reste sans mode démo, sur
`booksnap_e2e`. `queryE2eDb(sql, database = E2E_DATABASE)` (`support/e2e-db.js`) accepte la
base en second argument. Les tests du mode démo se placent dans un `test.describe` avec
`test.use({ baseURL: \`http://127.0.0.1:${DEMO_FRONTEND_PORT}\` })`. Pour un clic sur
« Sign in », utiliser `{ name: 'Sign in', exact: true }` (sinon la sous-chaîne attrape
« Sign in as … ») ; `signIn()` de `support/sign-in.js` le fait.

Noms : `feat-12: <titre anglais>`, comme le veut `.claude/spec/conventions.md`.

| Scénario | Niveau | Fichier de test | Pilote | Mise en place |
|---|---|---|---|---|
| en mode démo, l'écran de connexion présente les deux comptes de démo | end-to-end | `web/test/e2e/demo-sign-in.spec.js` | `page.goto('/login')` sur `:5181` ; `getByRole('region', { name: 'Demo accounts' })`, ses `listitem` filtrés par « Administrator » / « Librarian », leurs textes et `getByRole('button', { name: 'Sign in as Administrator' })` / `'Sign in as Librarian'` | instance démo, contexte neuf (sans session) |
| le bouton d'un compte de démo connecte le visiteur à ce compte | end-to-end | `web/test/e2e/demo-sign-in.spec.js` | clic « Sign in as Librarian » sur `/login` (`:5181`) ; puis `page` à l'URL `/`, titre `getByRole('heading', { level: 1, name: 'Library overview' })`, `nav span.user-name` = « Demo Librarian », et aucun lien `getByRole('link', { name: 'Users', exact: true })` (l'application ne montre le rôle que par ses entrées de navigation) | instance démo, sans session |
| le bouton de l'administrateur de démo connecte en administrateur | end-to-end | `web/test/e2e/demo-sign-in.spec.js` | clic « Sign in as Administrator » ; URL `/`, « Library overview », lien `getByRole('link', { name: 'Users', exact: true })` visible | instance démo, sans session |
| un compte de démo absent de la base donne l'erreur de connexion habituelle | end-to-end | `web/test/e2e/demo-sign-in.spec.js` | clic « Sign in as Librarian » ; `login-view [role=alert]` = « Email or password is incorrect. », URL toujours `/login` | rendre le compte absent : `queryE2eDb("UPDATE users SET email = 'absent-librarian@example.com' WHERE email = 'librarian@example.com'", DEMO_E2E_DATABASE)`, et rétablir l'email dans un `finally` (les autres tests du fichier en ont besoin) |
| hors mode démo, l'écran de connexion n'affiche aucun compte | end-to-end | `web/test/e2e/demo-sign-in.spec.js` | `page.goto('/login')` sur `:5180` (baseURL par défaut, hors du `describe` démo) ; attendre le formulaire (`#email`) ; aucune région « Demo accounts », aucun texte `admin@example.com` ni `booksnap-admin` | harnais habituel |
| sans configuration, le mode démo est désactivé | back integration | `server/src/test/java/net/booksnap/domain/demo/api/DemoModeControllerTest.java` | MockMvc `get("/api/v1/demo-mode")` sans `user()` ; statut 200, `$.enabled` = false, `$.accounts` vide, aucun `@` ni `booksnap-` dans le corps | `@SpringBootTest` + `@AutoConfigureMockMvc`, contexte par défaut (aucune propriété `booksnap.demo.*` posée par le test) ; base de dev, aucune écriture |
| en mode démo, l'API donne les comptes de démo sans session | back integration | `server/src/test/java/net/booksnap/domain/demo/api/DemoModeEnabledControllerTest.java` | MockMvc `get("/api/v1/demo-mode")` sans `user()` ; 200, `$.enabled` = true, `$.accounts` = les deux comptes du contrat ci-dessus, dans l'ordre | `@SpringBootTest(properties = "booksnap.demo.enabled=true")` + `@AutoConfigureMockMvc` ; base de dev, aucune écriture |

### Tests existants que cette story change

| Test | Affirme aujourd'hui | Remplacé par |
|---|---|---|
| `server/src/test/java/net/booksnap/config/ApiAuthorizationMatrixTest.java` — `leavesTheSignInPathOpen` | csrf, login et health répondent sans session | **étendu**, pas contredit : ajouter `GET /api/v1/demo-mode` → `200` sans session (critère 1, scénario « sans configuration ») |

Aucun test existant n'affirme un comportement que la spec change : hors mode démo,
l'écran de connexion et l'API restent identiques.

### Non automatisé

Aucun.

---

## Étapes

### 1. La configuration du mode démo

Nouveau `server/src/main/java/net/booksnap/domain/demo/DemoProperties.java` :

```java
@ConfigurationProperties("booksnap.demo")
public record DemoProperties(boolean enabled, List<Account> accounts) {
    public DemoProperties { accounts = accounts == null ? List.of() : List.copyOf(accounts); }
    public record Account(Role role, String email, String password) {}
}
```

L'activer par `@ConfigurationPropertiesScan` sur `BooksnapApplication` (ou
`@EnableConfigurationProperties(DemoProperties.class)` sur une classe de `config/`).

`application.properties`, nouveau bloc commenté en anglais, à la manière des autres :

```properties
booksnap.demo.enabled=${BOOKSNAP_DEMO_ENABLED:false}
booksnap.demo.accounts[0].role=admin
booksnap.demo.accounts[0].email=admin@example.com
booksnap.demo.accounts[0].password=booksnap-admin
booksnap.demo.accounts[1].role=librarian
booksnap.demo.accounts[1].email=librarian@example.com
booksnap.demo.accounts[1].password=booksnap-librarian
```

Le commentaire dit trois choses : désactivé, rien ne change ; les mots de passe sont
publics par nature (ceux du jeu de démo) et ne sont donc pas un secret commis ; une
source plus prioritaire qui fournit un élément de la liste la remplace **en entier**
(variables `BOOKSNAP_DEMO_ACCOUNTS_<n>_ROLE|EMAIL|PASSWORD`, toutes à donner).

Piège : un record lié par constructeur reçoit `null` pour une liste absente — d'où le
constructeur compact. Le démarrage échoue sur un rôle inconnu (conversion d'enum), ce qui
est le comportement voulu.

### 2. L'endpoint `GET /api/v1/demo-mode`

- DTO dans `server/src/main/java/net/booksnap/domain/demo/api/dto/` :
  `DemoModeResponse(boolean enabled, List<DemoAccountResponse> accounts)` et
  `DemoAccountResponse(Role role, String email, String password)`.
- `server/src/main/java/net/booksnap/domain/demo/api/DemoModeController.java`,
  `@RestController @RequestMapping("api/v1/demo-mode")`, un `@GetMapping` qui lit
  `DemoProperties` : désactivé → `new DemoModeResponse(false, List.of())`, **sans jamais
  regarder les comptes** ; activé → les comptes dans l'ordre de la configuration. Pas de
  service : aucune base, aucune logique au-delà de ce choix. Aucun paramètre
  `HttpServletRequest`/`HttpSession` : rien qui puisse créer une session.
- `SecurityConfig.authorize`, groupe « No session required », juste après la ligne
  csrf/login/logout :

```java
.requestMatchers(HttpMethod.GET, "/api/v1/demo-mode").permitAll()
```

  Méthode et chemin nommés, avant `anyRequest().authenticated()` qui reste la dernière.

Le GET n'est pas soumis au CSRF (Spring exempte GET). Un `permitAll` anonyme ne crée pas
de session : le contexte anonyme n'est pas sauvegardé, et rien n'appelle le request
cache. À vérifier dans le test de l'étape 7.

### 3. La requête Bruno

Nouveau dossier `server/API/DemoModeController/` : `folder.bru` (`seq: 13`, bloc `docs`
avec la ligne `GET /demo-mode   no session` et le contrat des deux réponses, en
rappelant que les mots de passe ne sont renvoyés qu'en mode démo) et
`get-demo-mode.bru` (`get { url: {{vipa}}/api/v1/demo-mode }`, `auth: inherit`, sur le
modèle de `server/API/AuthController/me.bru`).

### 4. La lecture côté front

- `web/src/api/api-routes.js` : `DEMO_MODE: '/api/v1/demo-mode'`.
- Nouveau `web/src/api/demo.js` : `getDemoMode()` → `{ enabled, accounts }`, par
  `apiFetch`, qui lève une `Error` avec `error.status` si `!response.ok`, comme
  `getCurrentUser` dans `auth.js`. Pas de cache ici : US-04 décidera s'il lui en faut un.
- `web/src/api/http.js` : ajouter `API_ROUTES.DEMO_MODE` à `SELF_REPORTING_PATHS` et une
  ligne au commentaire qui les justifie. Raison : le seul 401 possible sur cette route
  vient d'une session expirée, et l'annoncer depuis l'écran de connexion renverrait vers
  l'écran de connexion (point de vigilance de la spec).

### 5. L'encadré « Demo accounts » dans `login-view`

Dans `web/src/views/login-view/login-view.js` :

- Propriété d'état `_demoAccounts` (`[]` au départ). `connectedCallback` appelle
  `super.connectedCallback()` puis `_loadDemoAccounts()` : `getDemoMode()`, garder
  `accounts` si `enabled`, sinon `[]` ; tout échec → `[]` (critère 5). Pas d'`await`
  bloquant le rendu : l'encadré apparaît quand la réponse arrive.
- Extraire de `_handleSubmit` une méthode `_signIn(email, password)` qui porte le garde
  `isSubmitting`, `login`, `setAuthenticatedUser`, `Router.go(takeRememberedDestination() ?? DEFAULT_AFTER_LOGIN_PATH)`,
  `_messageFor` et `_clearPassword`. `_handleSubmit` lit le formulaire et l'appelle ; le
  bouton d'un compte l'appelle avec l'email et le mot de passe de la configuration.
  Mêmes erreurs, même page d'arrivée, par construction.
- `_renderDemoAccounts()`, rendu après `${this._renderError()}` : rien si la liste est
  vide ; sinon la section décrite dans la carte des tests (`aria-labelledby` vers le
  `<h2>`, `<ul>`, un `<li>` par compte, `button-bks` `type="button"`
  `label="Sign in as ${label}"`, `?disabled=${this.isSubmitting}`). Libellé par rôle :
  une constante locale `{ admin: 'Administrator', librarian: 'Librarian' }`, repli sur la
  valeur du rôle — **pas** `ROLES` de `account-options.js`, qui dit « Admin » (décision de
  la spec).
- `login-view-styles.js` : styles de l'encadré (séparé du formulaire, email et mot de
  passe lisibles et sélectionnables, par exemple en `code`).

Piège : le `button-bks` est form-associated ; placé hors du `<form>`, son
`type="button"` suffit, mais ne pas le mettre dans le formulaire, où un `type` oublié
soumettrait le formulaire vide.

### 6. Le harnais de bout en bout en mode démo

- `web/test/e2e/support/harness.js` : `DEMO_E2E_DATABASE`, `DEMO_BACKEND_PORT`,
  `DEMO_FRONTEND_PORT` (valeurs de la carte des tests).
- `server/scripts/run-e2e-backend.sh` : ajouter à la fin de
  `-Dspring-boot.run.arguments="…"` la variable `${BOOKSNAP_E2E_BACKEND_ARGS:-}`, et une
  ligne à `usage`. `parse_common_args` refuse tout argument inconnu : passer par
  l'environnement, pas par un drapeau.
- `web/playwright.config.js` : deux `webServer` de plus, **après** les deux existants
  (Playwright les démarre en série : le second `./mvnw` compile sur un `target/` déjà à
  jour au lieu de se battre avec le premier) — le backend
  `run-e2e-backend.sh --database ${DEMO_E2E_DATABASE}` avec
  `env: { BOOKSNAP_E2E_BACKEND_PORT: '8181', BOOKSNAP_E2E_BACKEND_ARGS: '--booksnap.demo.enabled=true' }`,
  `url` son `/actuator/health` ; puis `npx vite --port 5181 --strictPort` avec
  `BOOKSNAP_API_ORIGIN` vers `:8181`.
- `web/test/e2e/support/global-setup.js` : après les chargements existants,
  `reset-dev-db.sh --database ${DEMO_E2E_DATABASE} --yes` (le schéma existe : le backend
  `:8181` est déjà démarré quand `globalSetup` tourne).
- `web/test/e2e/support/e2e-db.js` : `queryE2eDb(sql, database = E2E_DATABASE)`.
- `web/test/e2e/support/sign-in.js` : `{ name: 'Sign in', exact: true }`.

### 7. Les tests de critères que la carte ne couvre pas

À écrire par l'implémenteur, hors scénarios :

- dans `DemoModeControllerTest` : la réponse ne pose pas de cookie `JSESSIONID` et
  `result.getRequest().getSession(false)` est `null` (critère 4) ;
- dans `web/test/e2e/demo-sign-in.spec.js`, instance démo : `page.route('**/api/v1/demo-mode', r => r.abort())`
  → le formulaire s'affiche, sans encadré (critère 5).

### 8. Documentation

`.claude/CLAUDE.md`, section « End-to-end » : le harnais démarre aussi une instance en
mode démo (`:8181`/`:5181`, base `booksnap_e2e_demo` chargée avec le jeu de démo) ;
aucune autre spec ne doit s'en servir sans raison. Même ajout dans
`.claude/spec/conventions.md`, puce « End-to-end setup », qui ne décrit qu'une base
`booksnap_e2e` sur `seed.sql`. Ne pas toucher le README de la
feature (sa ligne « un seul backend » décrit l'état d'avant la story).

### 9. Vérifier

`npm run lint` (puis `npm run format` si besoin) dans `web/` ; `./mvnw -q test` depuis
`server/` ; `npm run test:e2e -- test/e2e/demo-sign-in.spec.js` dans `web/`, puis un
fichier existant quelconque (par exemple `test/e2e/dashboard.spec.js`) pour constater que
le harnais habituel n'a pas bougé.

---

## Traçabilité des critères

| Critère de la spec | Étape |
|---|---|
| GET sous `/api/v1/`, sans session, ligne dans `SecurityConfig`, vérifiée par `ApiAuthorizationMatrixTest` | 2 (+ test existant étendu) |
| Fichier `.bru` | 3 |
| `booksnap.demo.enabled` à `false` par défaut, lisible de l'environnement ; comptes configurables, défauts du jeu de démo | 1 |
| Pas de jeton CSRF, pas de session ouverte | 2, 7 |
| Le front lit le mode à l'ouverture de l'écran ; échec → pas d'encadré | 4, 5, 7 |
| E2E contre un backend en mode démo sans changer les autres specs | 6, 9 |
| Critères permanents | 1–9 (lint, suite back, `.bru`, pas de migration, commentaires en anglais) |

Aucune étape sans critère : l'étape 8 tient la documentation des commandes à jour avec le
harnais que l'étape 6 change.

---

## Là où ça risque de casser

- **Étape 6, le second backend** : si le port `8181` ou `5181` est pris, `strictPort`
  et `reuseExistingServer: false` font échouer tout le run d'entrée. Si le backend démo
  démarre sans `--booksnap.demo.enabled=true` (variable mal transmise), les quatre tests
  démo échouent sur une région « Demo accounts » absente — vérifier d'abord
  `curl :8181/api/v1/demo-mode`.
- **Étape 6, `globalSetup`** : `reset-dev-db.sh` sans `--database` viderait la base de
  développement. Le paramètre est obligatoire ici.
- **Étape 5, la connexion par bouton** : si `_signIn` est appelé pendant qu'une connexion
  est en vol, le garde `isSubmitting` doit être dans `_signIn`, pas resté dans
  `_handleSubmit`.
- **Étape 1, liaison** : sans `@ConfigurationPropertiesScan`/`@EnableConfigurationProperties`,
  le contrôleur ne démarre pas (« No qualifying bean of type DemoProperties ») — échec
  visible dès le premier test back.
- **Tests existants qui se connectent** : si l'étape 6 oublie `exact: true` dans
  `signIn`, rien ne casse sur `:5180` aujourd'hui, mais tout test futur qui appelle
  `signIn` sur `:5181` échoue en mode strict (« resolved to 3 elements »).

---

## Problèmes trouvés dans la spec

Aucun. Une précision, sans amendement nécessaire : « l'application le présente comme
Demo Librarian, bibliothécaire » ne peut s'observer que par le nom dans la navigation et
l'absence de l'entrée « Users » — l'application n'affiche pas le rôle ; c'est ce que le
test vérifie, comme l'étape 2 de la vérification de bout en bout.
