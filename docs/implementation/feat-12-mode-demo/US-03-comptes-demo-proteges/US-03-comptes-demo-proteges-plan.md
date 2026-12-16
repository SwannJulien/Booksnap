# US-03 — Plan d'implémentation

[← Spec](US-03-comptes-demo-proteges-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin à travers le
> code tel qu'il était le 16/12/2026 et pourra être supprimé une fois la story livrée.

## État des lieux

- **Le mode démo existe (US-02)** : `DemoProperties` (`server/src/main/java/net/booksnap/domain/demo/DemoProperties.java`,
  `@ConfigurationProperties("booksnap.demo")`, `enabled` + `accounts[].role|email|password`),
  lié par `@ConfigurationPropertiesScan` sur `BooksnapApplication`. Les emails des comptes de
  démo y sont : c'est la seule désignation à utiliser (pas le nom, pas le rôle).
- **Rien ne protège encore un compte de démo.** Les cinq écritures de la spec passent par
  `UserController.updateUser` / `changeRole` / `deactivate` / `deleteUser` et
  `AuthController.changePassword`. Les refus « pas sur soi-même » sont levés **dans le
  contrôleur**, avant le service (`OwnAccountActionRefusedException`, 403). Les sessions sont
  fermées par le contrôleur **après** le service (`sessionInvalidator.invalidateAllOf`,
  `invalidateAllExcept`) ; `deactivate` les ferme même quand le service ne change rien (compte
  déjà désactivé) : un refus doit être une exception, jamais un retour anticipé.
- **`@Valid` passe avant le corps de la méthode** : un corps invalide répond 400 avant tout
  contrôle de démo. Sans écriture, donc sans conséquence ; mais les tests du refus doivent
  envoyer des corps valides.
- **Statuts déjà utilisés par `GlobalExceptionHandler`** : 400, 401, 403, 404, 409, 500. Aucun
  autre.
- **Front** : `apiFetch` (`web/src/api/http.js`) n'intercepte que 401 et 403. Les fonctions de
  `web/src/api/user.js` et `changePassword` (`web/src/api/auth.js`) lèvent déjà une `Error`
  dont `message` est celui du serveur et `status` celui de la réponse. Les quatre modales
  ignorent le message : `role-modal-bks` et `delete-account-modal-bks` font `catch {` → message
  fixe ; `account-modal-bks` traite 409 comme email pris ; `deactivate-modal-bks` traite 409 en
  rechargeant l'aperçu des emprunts.
- **La page Account est déjà bonne** pour tout statut autre que 409 :
  `account-view.js:130` affiche `error.message` tel quel. Avec un statut qui n'est ni 401, ni
  403, ni 409, elle n'a pas à changer (critère 5).
- **Tests standalone qui construisent les contrôleurs à la main** :
  `UserControllerUpdateTest`, `UserControllerRoleTest`, `UserControllerDeactivationTest`
  (`new UserController(mock(UserRepository.class), userService, sessionInvalidator)`) et
  `AuthControllerChangePasswordTest` (`new AuthController(...)`). Une dépendance de plus au
  constructeur les empêche de compiler.
- **Bruno** : `server/API/UserController/{updateUser,changeRole,deactivateUser,deleteUser}.bru`
  et `server/API/AuthController/change-password.bru` listent leurs refus dans leur bloc `docs`.
- **Jeu de démo** (`server/sql/demo.sql:66-69`) : ids 1 « Demo Administrator »
  `admin@example.com`, 2 « Demo Librarian » `librarian@example.com`, 3 « Marta Ruiz »
  `marta.ruiz@example.com` et 4 « Oliver Grant » `oliver.grant@example.com`, bibliothécaires.
  Aucun d'eux n'emprunte ni ne réserve.

---

## Choix de conception

- **Le refus d'un compte de démo répond `423 Locked`**, un statut que le projet n'utilise
  nulle part ailleurs. La spec impose : ni 401 ni 403 (`announceRefusal` les avale), le même
  statut pour les cinq endpoints, un `ApiError` ordinaire (pas de champ de raison), et un refus
  distinguable des 409 que deux modales interprètent déjà. Rejetés : (a) **409** — le seul
  moyen de le distinguer d'un « email pris » ou d'un « emprunt enregistré entre-temps » serait
  de comparer le texte du message dans le front, fragile, ou d'ajouter un champ à l'`ApiError`,
  que le critère 2 exclut ; (b) **400** — `account-modal-bks` et la page Account reçoivent déjà
  des 400 de validation (`PasswordRejectedException`, `InvalidCurrentPasswordException`,
  `BadRequestException`) ; le front ne saurait pas quand afficher le message du serveur à la
  place du sien ; (c) **422** — sémantique « requête bien formée mais invalide », plus proche
  d'une validation que d'une ressource verrouillée. 423 dit littéralement « cette ressource
  est verrouillée », n'est produit par rien d'autre dans l'application, et le front le teste
  par son statut comme il teste déjà 409. Revenir en arrière : une constante dans le handler et
  une dans le front (`DEMO_ACCOUNT_LOCKED`), plus les `.bru` ; peu coûteux tant que feat-13
  n'a rien construit dessus. Stories suivantes : aucune n'est contrainte (US-04 est
  uniquement front, US-05 sans rapport) ; une future limitation du visiteur en démo (hors
  feature) pourrait réutiliser le même statut.

Pas d'ADR proposé : le choix est facile à défaire. La raison du statut tient en une ligne de
commentaire sur le handler.

---

## Carte des tests

Section autonome : le rédacteur des tests la lit seule, sans les étapes.

**Contrat du refus** : sur un compte de démo, en mode démo, `PUT /api/v1/users/{id}`,
`PUT /api/v1/users/{id}/role`, `POST /api/v1/users/{id}/deactivate`,
`DELETE /api/v1/users/{id}` (appelés par un admin), et `POST /api/v1/auth/password` (appelé
par le compte de démo lui-même) répondent **423**, corps `ApiError`
`{timestamp, status: 423, message: "Demo accounts cannot be changed.", path}`. Sur un compte
de démo, ce refus passe avant le refus « pas sur soi-même » (403). Un corps invalide reste
refusé 400 avant tout : envoyer des corps valides. `POST /api/v1/users/{id}/reactivate` n'est
pas refusé. Un compte de démo est désigné par son **email** actuel, comparé sans casse aux
emails de `booksnap.demo.accounts` (par défaut `admin@example.com`, `librarian@example.com`).

**Corps valides** : édition `{"firstName","lastName","email"}` (un bibliothécaire n'a pas de
champ élève) ; rôle `{"role": "admin"}` ; mot de passe
`{"currentPassword": "booksnap-librarian", "newPassword": "<12 caractères ou plus>"}` ;
création `{"role": "librarian", "firstName", "lastName", "email"}`.

**Constructeurs des contrôleurs** : une dépendance de plus, en dernier argument,
`net.booksnap.domain.demo.service.DemoAccountGuard` (méthode `void refuseChangesTo(Long userId)`,
qui lève `net.booksnap.exception.user.DemoAccountChangeRefusedException` sur un compte de
démo) :
`new UserController(UserRepository, UserService, SessionInvalidator, DemoAccountGuard)` et
`new AuthController(AuthenticationManager, SecurityContextRepository, SessionAuthenticationStrategy, UserRepository, PasswordService, SessionInvalidator, DemoAccountGuard)`.

**Harnais de bout en bout du mode démo** (en place depuis US-02) : les tests se placent dans
un `test.describe` avec `test.use({ baseURL: \`http://127.0.0.1:${DEMO_FRONTEND_PORT}\` })`
(`support/harness.js`) ; la base de cette instance est `DEMO_E2E_DATABASE`
(`booksnap_e2e_demo`), chargée avec le jeu de démo, **partagée** par les specs du mode démo
(`demo-sign-in.spec.js` s'y connecte comme Demo Librarian et Demo Administrator) ; on la lit
et la prépare par `queryE2eDb(sql, DEMO_E2E_DATABASE)` (`support/e2e-db.js`). Connexion par
les boutons de l'écran de connexion : `page.goto('/login')` puis
`getByRole('button', { name: 'Sign in as Administrator' })` ou `'Sign in as Librarian'`, puis
attendre une URL autre que `/login`. Déconnexion : le bouton `getByRole('button', { name: 'Sign out' })`
de la navigation. Liste Users : `page.goto('/users')`, champ
`getByRole('searchbox', { name: 'Search by name or email' })`, ligne
`page.locator('users-view').locator('tr:has(td)').filter({ hasText: email })`, menu
`getByRole('button', { name: 'More actions' })` puis `getByRole('menuitem', { name: 'Edit' | 'Change role' | 'Deactivate' | 'Delete', exact: true })`
(même chemin que `edit-account.spec.js`, `openEditFor`). Modales : `account-modal-bks`
(bouton « Save »), `role-modal-bks`, `deactivate-modal-bks`, `delete-account-modal-bks` ; leur
message d'erreur est leur `[role=alert]` (`p.form-error`). Page Account : `/account`, champs
`#currentPassword`, `#newPassword`, `#confirmPassword`, bouton « Change password », message
`account-view p.message.error[role=alert]`.

Un test qui modifie la base du mode démo la remet en état dans un `afterEach`/`finally` (email,
nom, rôle, `is_active`, `last_login`) : si la protection manque, il ne doit pas casser
`demo-sign-in.spec.js`.

Noms : `feat-12: <titre anglais>`.

| Scénario | Niveau | Fichier de test | Pilote | Mise en place |
|---|---|---|---|---|
| en mode démo, un compte de démo ne peut pas changer son mot de passe | end-to-end | `web/test/e2e/demo-account-protection.spec.js` | « Sign in as Librarian » ; `/account` ; `#currentPassword` = `booksnap-librarian`, `#newPassword` et `#confirmPassword` = un mot de passe de 12 caractères ou plus ; « Change password » ; l'alerte de `account-view` = « Demo accounts cannot be changed. » ; puis « Sign out », « Sign in as Librarian » → URL `/`, `nav span.user-name` = « Demo Librarian » | instance démo, contexte neuf |
| en mode démo, un administrateur ne peut pas modifier un compte de démo | end-to-end | `web/test/e2e/demo-account-protection.spec.js` | « Sign in as Administrator » ; `/users`, ligne `librarian@example.com`, « Edit » ; champ « Email » = `someone@example.com` ; « Save » ; l'alerte de `account-modal-bks` = « Demo accounts cannot be changed. » ; `SELECT email FROM users WHERE id = 2` (ou par la liste après rechargement) = `librarian@example.com` | instance démo ; `afterEach` : `UPDATE users SET email = 'librarian@example.com', first_name = 'Demo', last_name = 'Librarian' WHERE id = 2` sur `DEMO_E2E_DATABASE` |
| en mode démo, l'administrateur de démo ne peut pas modifier son propre compte | end-to-end | `web/test/e2e/demo-account-protection.spec.js` | « Sign in as Administrator » ; `/users`, ligne `admin@example.com`, « Edit » ; champ « First name » changé ; « Save » ; alerte = « Demo accounts cannot be changed. » ; le nom du compte reste « Demo Administrator » (`nav span.user-name` après rechargement, ou la base) | instance démo ; remise en état de `first_name = 'Demo'` pour l'id 1 |
| en mode démo, le rôle d'un compte de démo ne peut pas être changé | end-to-end | `web/test/e2e/demo-account-protection.spec.js` | « Sign in as Administrator » ; `/users`, ligne `librarian@example.com`, « Change role » ; choisir Admin, confirmer ; l'alerte de `role-modal-bks` = « Demo accounts cannot be changed. » ; rôle en base `librarian` (ou colonne rôle de la liste après rechargement) | instance démo ; remise en état `role = 'librarian'` pour l'id 2 |
| en mode démo, un compte de démo ne peut pas être désactivé | end-to-end | `web/test/e2e/demo-account-protection.spec.js` | « Sign in as Administrator » ; `/users`, ligne `librarian@example.com`, « Deactivate », confirmer ; l'alerte de `deactivate-modal-bks` = « Demo accounts cannot be changed. » ; la ligne reste « Active » après rechargement ; puis « Sign out », « Sign in as Librarian » → connecté | instance démo ; remise en état `is_active = true` pour l'id 2 |
| en mode démo, un compte de démo jamais connecté ne peut pas être supprimé | end-to-end | `web/test/e2e/demo-account-protection.spec.js` | « Sign in as Administrator » ; `/users`, ligne `librarian@example.com` : « Delete » présent dans le menu ; le choisir, confirmer ; l'alerte de `delete-account-modal-bks` = « Demo accounts cannot be changed. » ; `SELECT count(*) FROM users WHERE email = 'librarian@example.com'` = 1 | instance démo ; **avant** : `UPDATE users SET last_login = NULL WHERE email = 'librarian@example.com'` sur `DEMO_E2E_DATABASE` — d'autres tests s'y sont déjà connectés, et « Delete » n'est proposé que sur un compte jamais utilisé |
| en mode démo, un bibliothécaire qui n'est pas un compte de démo se désactive normalement | back integration | `server/src/test/java/net/booksnap/domain/demo/DemoAccountProtectionTest.java` | MockMvc `post("/api/v1/users/{id}/deactivate")` sur l'id de `marta.ruiz@example.com`, `.with(user(adminPrincipal)).with(csrf())` → 200, `$.active` = false, `is_active` = false en base | `@SpringBootTest(properties = "booksnap.demo.enabled=true")` + `@AutoConfigureMockMvc` + `@Transactional` (même contexte que `DemoModeEnabledControllerTest`) ; `adminPrincipal = new AuthenticatedUser(userRepository.findByEmail("admin@example.com").orElseThrow(), "irrelevant")`, comme `AccountDeletionTest` ; base de dev avec le jeu de démo |
| en mode démo, un compte créé par un visiteur avec le nom d'un compte de démo n'est pas protégé | back integration | `server/src/test/java/net/booksnap/domain/demo/DemoAccountProtectionTest.java` | `post("/api/v1/users")` `{"role":"librarian","firstName":"Demo","lastName":"Librarian","email":"copycat@example.com"}` → 201, lire `$.id` ; puis `put("/api/v1/users/{id}")` `{"firstName":"Demo","lastName":"Librarian","email":"copycat2@example.com"}` → 200, email en base `copycat2@example.com` | idem, admin de démo, rollback |
| hors mode démo, les comptes de démo se modifient comme les autres | back integration | `server/src/test/java/net/booksnap/domain/demo/DemoAccountProtectionDisabledTest.java` | `put("/api/v1/users/{id}")` sur l'id de `librarian@example.com`, `firstName` changé, `lastName` « Librarian », email inchangé → 200, `first_name` changé en base | `@SpringBootTest` sans propriété (contexte par défaut, mode démo désactivé) + `@AutoConfigureMockMvc` + `@Transactional` ; admin `admin@example.com` |
| le refus d'un compte de démo est expliqué par l'API | back integration | `server/src/test/java/net/booksnap/domain/demo/DemoAccountProtectionTest.java` | sur l'id de `librarian@example.com`, en admin de démo : `put /api/v1/users/{id}` (email changé), `put /api/v1/users/{id}/role` (`admin`), `post /api/v1/users/{id}/deactivate`, `delete /api/v1/users/{id}` ; en Demo Librarian lui-même : `post /api/v1/auth/password` avec le bon mot de passe actuel. Chacun → 423, `$.status` = 423, `$.message` = « Demo accounts cannot be changed. ». Rien d'écrit : ligne `users` (email, prénom, rôle, `is_active`, `last_modified_by`, `last_modified_date`) et `auth_identity.password_hash` identiques avant et après (`entityManager.flush(); entityManager.clear()` avant de relire, comme `AccountDeletionTest.afterWrite`) | idem ; pour la suppression, poser d'abord `last_login = NULL` sur le compte (sans quoi un refus 409 « compte utilisé » masquerait l'absence de protection) |

### Tests existants que cette story change

| Test | Affirme aujourd'hui | Remplacé par |
|---|---|---|
| `server/src/test/java/net/booksnap/domain/user/api/UserControllerUpdateTest.java` — `setUp` | rien de changé dans ses assertions | **adapté, pas contredit** : `new UserController(..., sessionInvalidator, mock(DemoAccountGuard.class))` (un mock ne refuse rien : comportement inchangé) |
| `server/src/test/java/net/booksnap/domain/user/api/UserControllerRoleTest.java` — `setUp` | idem | idem |
| `server/src/test/java/net/booksnap/domain/user/api/UserControllerDeactivationTest.java` — `setUp` | idem | idem |
| `server/src/test/java/net/booksnap/domain/auth/api/AuthControllerChangePasswordTest.java` — `setUp` | idem | idem, `mock(DemoAccountGuard.class)` en dernier argument de `new AuthController(...)` |

Aucun test existant n'affirme un comportement que la spec change : hors mode démo, tout reste
identique.

### Non automatisé

Aucun.

---

## Étapes

### 1. L'exception et son statut

- Nouveau `server/src/main/java/net/booksnap/exception/user/DemoAccountChangeRefusedException.java`,
  `RuntimeException` à message fixe « Demo accounts cannot be changed. » (constructeur sans
  argument, comme `EmailTakenException`).
- `GlobalExceptionHandler` : un `@ExceptionHandler(DemoAccountChangeRefusedException.class)`
  à côté de `handleOwnAccountActionRefused`, qui renvoie un `ApiError` avec
  `HttpStatus.LOCKED`. Un commentaire d'une ligne dit pourquoi ni 403 (avalé par
  `announceRefusal`) ni 409 (déjà interprété par les modales) : c'est exactement le genre de
  contrainte que le code ne dit pas.

### 2. Le garde `DemoAccountGuard`

Nouveau `server/src/main/java/net/booksnap/domain/demo/service/DemoAccountGuard.java`,
`@Component`, construit avec `DemoProperties` et `UserRepository` :

```java
public void refuseChangesTo(Long userId)
```

- mode désactivé → retour immédiat, **sans requête** (hors mode démo, rien ne change, pas même
  un `SELECT`) ;
- sinon `userRepository.findById(userId)` ; compte absent → ne rien faire (le service répondra
  404 comme aujourd'hui) ; email du compte égal, **sans casse** (`equalsIgnoreCase`), à l'un
  des `DemoProperties.accounts()[].email` → `throw new DemoAccountChangeRefusedException()`.

L'email lu est celui **en base**, pas celui de la requête : c'est le compte visé qu'on protège,
et un compte créé par un visiteur avec le nom « Demo Librarian » n'a pas un email de démo
(`users.email` est unique, sans casse). Pas de reconnaissance par rôle ni par nom.

### 3. `UserController`

Ajouter `DemoAccountGuard` en dernier argument du constructeur. Appeler
`demoAccountGuard.refuseChangesTo(id)` en **première** instruction de `updateUser`,
`changeRole`, `deactivate` et `deleteUser` — avant le refus « pas sur soi-même », avant le
service, donc avant toute écriture et toute fermeture de session (critère 3). Pas dans
`reactivate` (décision de la spec).

Placé avant le contrôle « pas sur soi-même » : sur un compte de démo, la réponse est toujours
celle de la démo, quel que soit l'appelant — le scénario « refus expliqué par l'API » ne
distingue pas l'appelant.

À partir d'ici, les quatre tests standalone ne compilent plus tant que leur `setUp` n'a pas
reçu le nouvel argument : c'est le rédacteur des tests qui l'ajoute (carte des tests).

### 4. `AuthController.changePassword`

Ajouter `DemoAccountGuard` en dernier argument du constructeur ;
`demoAccountGuard.refuseChangesTo(authenticatedUser.getId())` en première instruction de
`changePassword`, avant `passwordService.changePassword` et `invalidateAllExcept`. Le refus
passe donc aussi avant la vérification du mot de passe actuel : sans enjeu, ces mots de passe
sont publics.

### 5. Le front affiche le message du serveur

- `web/src/api/user.js` : `export const DEMO_ACCOUNT_LOCKED = 423;` (le statut que les
  modales distinguent, nommé une fois plutôt que `423` dans quatre fichiers).
- `account-modal-bks.js` (`_handleSubmit`, catch) : avant la branche 409,
  `error.status === DEMO_ACCOUNT_LOCKED` → `this._formError = error.message`.
- `role-modal-bks.js` et `delete-account-modal-bks.js` : `catch {` devient `catch (error)` ;
  `this._error = error.status === DEMO_ACCOUNT_LOCKED ? error.message : CHANGE_ERROR` (resp.
  `DELETE_ERROR`), toujours sous le garde `this._attempt === attempt`.
- `deactivate-modal-bks.js` : branche `DEMO_ACCOUNT_LOCKED` **avant** la branche 409, qui pose
  `this._error = err.message` sans appeler `_loadPreview()` (critère 4).
- `web/src/views/account-view/account-view.js` : **aucun changement** — 423 n'est pas 409,
  le message est déjà affiché tel quel (critère 5).

### 6. Bruno

Une ligne dans le bloc `docs` de `server/API/UserController/updateUser.bru`, `changeRole.bru`,
`deactivateUser.bru`, `deleteUser.bru` et `server/API/AuthController/change-password.bru`,
à la suite des refus déjà listés : `423 "Demo accounts cannot be changed." in demo mode, on a demo account.`
Les requêtes elles-mêmes ne changent pas (critère 6).

### 7. Les tests de critères que la carte ne couvre pas

À écrire par l'implémenteur, hors scénarios, dans les tests standalone existants :
`UserControllerUpdateTest`, `UserControllerRoleTest`, `UserControllerDeactivationTest`,
`AuthControllerChangePasswordTest` — le garde mocké lève `DemoAccountChangeRefusedException`
(`doThrow(...).when(guard).refuseChangesTo(ID)`) → 423, `$.message`, et
`verify(userService | passwordService, never())`, `verify(sessionInvalidator, never())`
(critère 3 : aucune session fermée). Pour la suppression, l'un de ces fichiers ou un test du
garde suffit : `deleteUser` ne ferme pas de session.

### 8. Vérifier

`npm run lint` (puis `npm run format`) dans `web/` ; `./mvnw -q test` depuis `server/` ;
`npm run test:e2e -- test/e2e/demo-account-protection.spec.js test/e2e/demo-sign-in.spec.js`
dans `web/` (le second pour constater que la base démo partagée n'a pas été abîmée).

---

## Traçabilité des critères

| Critère de la spec | Étape |
|---|---|
| Ni 403 ni 401, même statut pour les cinq refus | 1 (423), 3, 4 |
| Corps `ApiError` ordinaire, message « Demo accounts cannot be changed. » | 1 |
| Refus avant toute écriture, aucune session fermée, aucun journal | 2, 3, 4, 7 |
| Les quatre modales affichent le message du serveur pour ce refus, gardent les leurs sinon ; pas de rechargement des emprunts | 5 |
| Page Account : message tel quel, sans suffixe | 5 (aucun changement nécessaire, grâce au statut de l'étape 1) |
| `.bru` inchangés pour une réussite ; un refus documenté cite le nouveau statut | 6 |
| Critères permanents | 1–8 (tests nommés `feat-12:`, suite back, e2e du fichier, lint, pas de migration, commentaires en anglais) |

Aucune étape sans critère.

---

## Là où ça risque de casser

- **Étape 3, la compilation des tests** : `./mvnw -q test` échoue à la compilation
  (`constructor UserController in class UserController cannot be applied to given types`)
  tant que les quatre `setUp` n'ont pas le nouvel argument. Attendu ; c'est le rédacteur des
  tests qui les met à jour.
- **Étape 2, l'oubli du mode désactivé** : si le garde interroge la base même hors mode
  démo, rien ne casse visiblement ; mais si sa comparaison est faite **sans** vérifier
  `enabled()`, `DemoAccountProtectionDisabledTest` échoue en 423 — la base de dev contient
  `librarian@example.com`.
- **Étape 2, la casse** : une comparaison par `equals` laisse passer un compte de démo dont
  l'email a été saisi avec une autre casse en base (le jeu de démo l'écrit en minuscules ;
  l'écart ne se verrait qu'avec une configuration écrite autrement).
- **Scénario « supprimé »** : si `last_login` n'est pas remis à `NULL`, le menu ne propose
  pas « Delete » (e2e) ou l'API refuse en 409 « compte utilisé » (back) — un faux vert si le
  test n'attend que « refusé ». Le test doit attendre 423.
- **Étape 5, la modale de désactivation** : si la branche 423 est placée après la branche 409,
  rien ne casse (423 ≠ 409), mais une écriture `err.status >= 400` ou un `else` réorganisé
  rechargerait l'aperçu ; garder la branche 423 en tête.
- **Base démo partagée en e2e** : un build où la protection manque laisse Demo Librarian
  modifié dans `booksnap_e2e_demo` ; sans remise en état dans les `afterEach`, c'est
  `demo-sign-in.spec.js` qui échoue ensuite, loin de la cause.

---

## Problèmes trouvés dans la spec

Aucun.
