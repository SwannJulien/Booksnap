# US-05 — Plan d'implémentation

[← Spec](US-05-desactiver-un-compte-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin dans le code
> tel qu'il était le 2026-12-10 et peut être supprimé une fois la story livrée.

## État des lieux

Ce qui existe déjà et que la story réutilise sans y toucher :

- **Connexion refusée** à un compte dont `is_active` n'est pas `TRUE`
  (`UserDetailsServiceImpl.loadUserByUsername`), avec le message générique que
  l'écran traduit par « Email or password is incorrect. ».
- **Recherche du comptoir** : `UserController.searchUsers` →
  `UserRepository.searchActiveUsers` (`u.isActive = true`, donc `NULL` exclu). Les
  deux modales (`loan-modal-bks`, `hold-modal-bks`) passent par `searchUsers` de
  `web/src/api/user.js`. Le scénario « n'est plus proposé au comptoir » est déjà vrai ;
  il lui manque son test.
- **Fermeture des sessions** : `SessionInvalidator.invalidateAllOf(Long userId)`
  (US-04), appelée par le contrôleur *après* le retour du service transactionnel
  (`UserController.changeRole`). Le message « Your session has expired… » est déjà
  affiché par l'application sur le premier `401` (`web/src/api/http.js`).
- **Refus sur son propre compte** : `OwnAccountActionRefusedException` → `403`
  `ApiError` (`GlobalExceptionHandler.handleOwnAccountActionRefused`), testé dans le
  contrôleur avec `caller != null && caller.getId().equals(id)` (le principal est `null`
  sous `user("…").roles(…)`, cf. NOTES).
- **Expiration d'une réservation `active`** : `HoldServiceImpl.expireHold(Long)`,
  `@Transactional` (REQUIRED, donc rejoint une transaction englobante) ; flush de
  l'expiration, `entityManager.refresh(copy)`, `promoteNextPendingHold(copy)`. Le
  trigger `fn_sync_copy_on_hold_update` (`V1`) ne libère la copie que si
  `OLD.status = 'active'` : passer une `pending` à `expired` ne touche aucune copie.
  `fn_log_hold_event` (`V16`) écrit `hold_expired` dans les deux cas.
- **Emprunt en cours** : `net.booksnap.domain.borrowing.Status.ACTIVE`
  (`borrowed`, `overdue`). `lost` et `returned` n'y sont pas — exactement la règle
  de la spec. FEAT10 US-01 est livrée (`POST /borrowings/{id}/lost`).
- **Liste « Users »** : `users-view` construit le menu de ligne dans `_rowTpl`
  (« Edit » toujours, « Change role » sauf sur sa propre ligne) et route
  `dropdown-selected-option` dans `_handleDropdownAction`. Modèle de modale :
  `role-modal-bks` (le `{Name}` de US-04 est son getter `_name` : prénom + nom, ou
  l'email). Modèle d'aperçu avant confirmation : `mark-lost-modal-bks` +
  `GET /borrowings/{id}/lost-preview`.
- **Dates et retard** dans les autres listes : `formatDate` de
  `web/src/utils/dateFormatter.js`, et « en retard » = `status === 'overdue'`
  (`borrowing-view.js`).

Ce qui manque :

- aucun endpoint `deactivate` / `reactivate` / aperçu ; aucune règle `SecurityConfig`
  pour `/users/*/…` hors `role` ;
- `BorrowingServiceImpl.createBorrowing` (l. 68) et `HoldServiceImpl.createHold`
  (l. 63) chargent l'élève par `findById` sans regarder `is_active` ;
- aucune requête « emprunts / réservations d'un compte » (`BorrowingRepository` et
  `HoldRepository` ne cherchent que par copie, livre ou statut) ;
- `REGLES-METIER-ACCES.md` §6 dit l'inverse de la story, **à deux endroits** : la
  dernière phrase, et la ligne « Désactivé » du tableau (« les emprunts en cours et
  les réservations sont conservés »).

Course possible que la spec ne cite pas mais que le code ouvre : l'insertion d'un
`borrowing` ou d'un `hold` prend un `FOR KEY SHARE` sur la ligne `users` (clé
étrangère), qui **ne bloque pas** une mise à jour de `is_active`. Sans verrou
explicite, un prêt et une désactivation simultanés peuvent valider tous les deux, et
laisser un compte désactivé avec un emprunt en cours. L'étape 3 et l'étape 5 ferment
cette course.

---

## Choix de conception

Aucun. Les endpoints suivent `PUT /users/{id}/role` et `GET /borrowings/{id}/lost-preview`,
les refus suivent `ApiError`, l'expiration passe par `expireHold` comme l'exige la
spec. Les verrous ajoutés aux créations de prêt et de réservation (étape 3) ne changent
aucun contrat et se retirent en une ligne.

---

## Carte des tests

Autonome : le test-writer ne lit que cette section et la spec.

**Contrats créés par la story, contre lesquels les tests sont écrits :**

- `POST /api/v1/users/{id}/deactivate` — sans corps. `200` + le compte (`UserResponse` :
  `id, firstName, lastName, email, role, active, keyStage, house, parentEmail, sex, hasPassword`) ;
  `403` `ApiError` `"You cannot deactivate your own account."` ; `404` `ApiError` ;
  `409` `ApiError` `"This account has loans in progress."`. Un compte déjà désactivé
  répond `200` sans rien changer.
- `POST /api/v1/users/{id}/reactivate` — sans corps. `200` + le compte ; `404`.
- `GET /api/v1/users/{id}/deactivation-preview` — `200`
  `{ "loansInProgress": [{ "borrowingId", "title", "identificationCode", "endDate", "late" }], "holdsToExpire": n }`,
  emprunts triés par échéance ; `404`.
- `POST /api/v1/borrowings` et `POST /api/v1/holds` pour un compte désactivé : `409`
  `ApiError` `"This account is deactivated."`.
- Front : `deactivate-modal-bks` et `reactivate-modal-bks`
  (`web/src/features/user/`), ouvertes par les entrées « Deactivate » / « Reactivate »
  (`role="menuitem"`) du menu « More actions » d'une ligne de `users-view`. Titres
  `h2` « Deactivate account » / « Reactivate account ». Boutons `button-bks` :
  « Deactivate » + « Cancel », « Close » seul (refus), « Reactivate » + « Cancel ».
  Refus : une ligne par emprunt avec titre, code de copie, échéance au format
  `formatDate` (`Oct 12, 2026`) et « Late » pour un emprunt `overdue`.

**Préparation commune, back (intégration)** : base de développement
(`docker compose up -d db`), `@SpringBootTest` + `@AutoConfigureMockMvc` +
`@Transactional` — `lifecycle_event` est en ajout seul, tout doit être annulé. Ne
supposer aucun rôle ni compte de la base de dev : insérer ses élèves
(`INSERT INTO users (first_name, last_name, email) VALUES (…) RETURNING id`,
`is_active` vaut `true` par défaut) ; un compte désactivé se prépare par
`UPDATE users SET is_active = false`. Livres et copies par `POST /api/v1/books` /
`POST /api/v1/copies` en admin, prêts par `POST /api/v1/borrowings`, retour et perte
par `POST /api/v1/borrowings/{id}/return` et `/lost` — modèles : `createBook`,
`addCopy`, `borrow`, `markLost`, `makeOverdue` (`UPDATE borrowing SET status = 'overdue'`)
dans `LostLoanTest`. Réservations par SQL, avec `created_date` **explicite et
distinct** (dans une transaction de test, `now()` est figé : sans cela l'ordre de file
est indéterminé) — modèles `insertPendingHold` / `insertHold` de
`HoldExpirationTest` (une `active` insérée avec `copy_id` passe la copie `on_hold` par
trigger). Après chaque écriture MockMvc ou SQL : `entityManager.flush()` puis
`clear()`, sinon une entité en cache masque ce que les triggers ont écrit (modèle
`LostLoanTest.afterWrite`). Principal admin : `user("admin@booksnap.net").roles("ADMIN")`
(le contrôleur reçoit alors un principal `null`, ce qui est voulu) ; pour viser son
propre compte, `user(new AuthenticatedUser(account, "$2a$10$irrelevant"))` avec l'id
du compte visé (modèle `UserTest.anAdministratorCannotChangeTheirOwnRole`). Écritures
avec `csrf()`.

**Préparation commune, end-to-end** : `web/test/e2e/support/` — `signIn`,
`openSession(browser, account)` pour un second navigateur, `ACCOUNTS`
(Alice admin, Bob bibliothécaire, Clara élève, mot de passe `E2E_PASSWORD`),
`queryE2eDb`, et dans `lifecycle-fixtures.js` : `createBook` (une copie à Preschool,
id 1), `addCopy`, `borrowFor(page, userId, copyId)`, `giveBack`, `markLost`,
`csrfToken`, `searchCatalogFor`, `expandBook`, `copyRow`. Modèle de fichier :
`web/test/e2e/change-role.spec.js` (`findAccountRow`, `openUsersAsAdmin`,
`expectSessionClosed`, `attemptSignIn`). Pièges connus :

- **`archive-view.spec.js` laisse deux emprunts `borrowed` de Clara** dans
  `booksnap_e2e`, et il passe avant ce fichier : en `beforeEach`, clore les emprunts
  en cours de Clara (`UPDATE borrowing SET status = 'returned' WHERE user_id = … AND status IN ('borrowed','overdue')`)
  et ses réservations `pending`/`active` (`UPDATE hold SET status = 'expired' …`).
- En `afterEach`, remettre `is_active = true` pour Clara et Bob : un compte laissé
  désactivé casse tous les fichiers suivants (`edit-account`, `holds`, `users-view`…).
- Ne créer aucun compte : `users-view.spec.js` refuse de démarrer au-delà de 25
  comptes actifs. Les autres élèves des fixtures (Daniel Smith, Emma Wilson) n'ont pas
  de mot de passe mais servent d'emprunteurs et de réservataires par l'API.
- `{ name: 'Close', exact: true }` et `{ name: 'Cancel', exact: true }` : le « × » de
  `modal-bks` s'appelle « Close modal ».
- « À sa prochaine action » : cliquer un lien de navigation qui charge des données
  (« Archive »), jamais `page.reload()`.
- La modale de prêt s'ouvre sur « Do you want to make a loan? » : cliquer « Yes »
  avant de chercher ; viser les champs par placeholder (« Search a student... » pour
  le prêt, « Search a student by name, surname or email... » pour la réservation), pas
  par `name="student-search"` (deux champs).
- Une réservation `pending` se pose par l'API (`POST /api/v1/holds` `{ userId, copyId }`)
  sur un livre dont la seule copie est prêtée à un autre élève ; elle devient `active`
  quand cette copie est rendue (`giveBack`).

| Scénario | Niveau | Fichier de test | Pilote | Préparation |
|---|---|---|---|---|
| la confirmation annonce ce que la désactivation déclenche | end-to-end | `web/test/e2e/deactivate-account.spec.js` | `/users` en Alice, ligne de Clara → « More actions » → menuitem « Deactivate » → `deactivate-modal-bks` | Clara sans emprunt en cours ; livre A (copie prêtée à Emma, réservation de Clara → `pending`) ; livre B (copie prêtée à Emma, réservation de Clara, `giveBack` → `active`) |
| un compte qui a des emprunts en cours ne peut pas être désactivé | end-to-end | `web/test/e2e/deactivate-account.spec.js` | idem ; boutons de la modale ; colonne Status de la ligne | deux livres `createBook` prêtés à Clara par `borrowFor` ; le second passé `overdue` par `queryE2eDb` (`status = 'overdue'`, `end_date` dans le passé) |
| l'API refuse de désactiver un compte qui a un emprunt en cours (`borrowed`, `overdue`) | intégration | `server/src/test/java/net/booksnap/domain/user/api/AccountDeactivationTest.java` | `POST /api/v1/users/{id}/deactivate` | élève inséré, un prêt par l'API, passé `overdue` pour le second exemple ; une réservation `pending` à lui pour vérifier qu'elle ne change pas ; lire `users.is_active` et `hold.status` en SQL |
| un emprunt clos ne bloque plus la désactivation (rendu, marqué comme perdu) | intégration | `AccountDeactivationTest.java` | `POST /api/v1/borrowings/{id}/return` ou `/lost`, puis `POST /api/v1/users/{id}/deactivate` | élève inséré, un prêt par l'API ; flush/clear entre les requêtes |
| l'administrateur désactive un élève | end-to-end | `web/test/e2e/deactivate-account.spec.js` | modale → « Deactivate » ; select `Status` de `users-view` (« Active » / « Deactivated ») | Clara sans emprunt en cours |
| un compte désactivé ne peut plus se connecter | end-to-end | `web/test/e2e/deactivate-account.spec.js` | `/login`, `#email`, `#password`, bouton « Sign in » | Clara désactivée (par l'API en Alice ou `queryE2eDb`) |
| une session ouverte est fermée à la désactivation | end-to-end | `web/test/e2e/deactivate-account.spec.js` | session de Bob (`openSession`) ; Alice désactive Bob par la modale ; Bob clique « Archive » ; `GET /api/v1/auth/me` depuis la session de Bob → 401 | Bob sans emprunt en cours |
| une session ouverte est fermée à la désactivation (ordre : après validation, pas sur refus) | back unitaire | `server/src/test/java/net/booksnap/domain/user/api/UserControllerDeactivationTest.java` | `UserController.deactivate` en MockMvc standalone ; `UserService.deactivate(Long)` et `SessionInvalidator` mockés | modèle `UserControllerRoleTest` (principal `AuthenticatedUser` d'id 7, cible 42) : `invalidateAllOf(42)` appelé après `deactivate(42)` ; jamais appelé si le service lève (`UserNotFoundException`, refus 409) ni sur sa propre ligne (403) |
| un compte désactivé n'est plus proposé au comptoir | end-to-end | `web/test/e2e/deactivate-account.spec.js` | Bob : catalogue → copie → « Borrow book » → « Yes » → champ « Search a student... » ; puis « Hold a book » → champ de réservation | Clara désactivée ; un livre avec copie disponible (prêt) ; un livre dont la seule copie est prêtée à Emma (réservation) |
| l'API refuse un prêt ou une réservation pour un compte désactivé | intégration | `AccountDeactivationTest.java` | `POST /api/v1/borrowings` `{ userId, copyId }` ; `POST /api/v1/holds` `{ userId, copyId }` | élève inséré puis désactivé ; copie disponible (prêt) ; livre dont la seule copie est prêtée à un autre élève (réservation) ; compter `borrowing` / `hold` de l'élève avant et après |
| une réservation en attente expire à la désactivation | intégration | `AccountDeactivationTest.java` | `POST /api/v1/users/{id}/deactivate` ; file lue en SQL | livre dont la seule copie est prêtée ; réservations `pending` de l'élève (la plus ancienne) puis de deux autres élèves, `created_date` distincts ; après : la sienne `expired`, la plus ancienne restante est la tête de file (`ORDER BY created_date` parmi les `pending`) |
| une copie mise de côté passe au suivant de la file | intégration | `AccountDeactivationTest.java` | `POST /api/v1/users/{id}/deactivate` | livre, une copie à Preschool ; réservation `active` de l'élève sur cette copie (copie `on_hold`) ; réservation `pending` d'un autre élève pour ce livre à Preschool ; après : la première `expired`, la seconde `active` avec ce `copy_id`, copie `on_hold` |
| une copie mise de côté sans suivant redevient disponible | intégration | `AccountDeactivationTest.java` | `POST /api/v1/users/{id}/deactivate` | réservation `active` de l'élève sur une copie, aucune autre `pending` pour ce livre à cette bibliothèque ; après : copie `available` |
| réactiver un compte | end-to-end | `web/test/e2e/deactivate-account.spec.js` | `/users`, select Status « Deactivated », ligne de Clara → « Reactivate » → `reactivate-modal-bks` → « Reactivate » ; puis connexion de Clara ; puis modale de prêt de Bob | Clara désactivée par `queryE2eDb` |
| les réservations ne reviennent pas à la réactivation | intégration | `AccountDeactivationTest.java` | `POST …/deactivate` puis `POST /api/v1/users/{id}/reactivate` | élève avec une réservation `pending` ; après : `is_active = true`, réservation toujours `expired` |
| le menu propose l'action qui correspond au statut | end-to-end | `web/test/e2e/deactivate-account.spec.js` | select Status « All statuses » ; menus de deux lignes | Daniel Smith passé `is_active = false` par `queryE2eDb` (restaurer en `afterEach`) ; Clara active |
| abandonner la désactivation | end-to-end | `web/test/e2e/deactivate-account.spec.js` | modale → « Cancel » ; colonne Status ; `hold` en SQL | Clara sans emprunt, une réservation `pending` (comme le premier scénario) |
| l'administrateur ne peut pas se désactiver lui-même | end-to-end | `web/test/e2e/deactivate-account.spec.js` | menu de la ligne d'Alice (« Edit » visible, pas « Deactivate ») ; `POST /api/v1/users/{aliceId}/deactivate` depuis la session d'Alice (`page.request.fetch` + `X-XSRF-TOKEN`) | Alice connectée ; vérifier `is_active` d'Alice en SQL |
| répéter le geste ne change rien | intégration | `AccountDeactivationTest.java` | `POST /api/v1/users/{id}/deactivate` | élève inséré avec `is_active = false` |
| un compte inconnu | intégration | `AccountDeactivationTest.java` | `POST /api/v1/users/999999999/deactivate` | — |
| seul l'administrateur désactive ou réactive (LIBRARIAN désactive, LIBRARIAN réactive, USER désactive) | intégration | `AccountDeactivationTest.java` | `POST …/deactivate`, `POST …/reactivate` avec `user("…").roles("LIBRARIAN" / "USER")` | élève actif (pour désactiver) ou désactivé (pour réactiver) ; `is_active` inchangé |

### Tests existants que cette story change

| Test | Affirme aujourd'hui | Remplacé par |
|---|---|---|
| `server/src/test/java/net/booksnap/config/ApiAuthorizationMatrixTest.java` — `permissionMatrix` | 45 endpoints, sans les trois nouveaux | ajouter `POST /api/v1/users/{ABSENT_ID}/deactivate`, `POST …/reactivate`, `GET …/deactivation-preview`, tous `ADMIN_ONLY` (critère « règles déclarées dans `SecurityConfig` et ajoutées à `ApiAuthorizationMatrixTest` ») ; mettre à jour le compte dans la Javadoc de `permissionMatrix` |

Aucun autre test n'affirme qu'un compte désactivé peut emprunter ou réserver, ni la
liste exacte du menu de ligne de « Users » (`change-role.spec.js` n'affirme que
« Edit » visible et « Change role » absent sur la ligne d'Alice).

### Non automatisé

Aucun.

---

## Étapes

### 1. Exceptions et handlers

`server/src/main/java/net/booksnap/exception/user/` :

- `AccountHasLoansInProgressException` — message `"This account has loans in progress."` ;
- `AccountDeactivatedException` — message `"This account is deactivated."`.

Dans `GlobalExceptionHandler`, un handler `409` `ApiError` pour chacune, sur le modèle
de `handleEmailTaken`. Le refus de soi-même réutilise
`OwnAccountActionRefusedException("You cannot deactivate your own account.")`.

`AccountDeactivatedException` sort en `ApiError` simple, pas en `HoldRefusedError` :
c'est ce que dit le critère ; `hold-modal-bks` ne verra jamais ce cas (le compte n'y
est pas proposé).

### 2. Requêtes

`UserRepository` :

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("SELECT u FROM User u WHERE u.id = :id")
Optional<User> findByIdForUpdate(@Param("id") Long id);

@Lock(LockModeType.PESSIMISTIC_READ)   // FOR SHARE
@Query("SELECT u FROM User u WHERE u.id = :id")
Optional<User> findByIdForShare(@Param("id") Long id);
```

`BorrowingRepository` :

- `boolean existsByUserIdAndStatusIn(Long userId, Collection<Status> statuses)` ;
- `@EntityGraph(attributePaths = {"copy", "copy.book"}) List<Borrowing> findByUserIdAndStatusInOrderByEndDateAsc(Long userId, Collection<Status> statuses)`.

`HoldRepository` :

- `long countByUserIdAndStatusIn(Long userId, Collection<Status> statuses)` ;
- `@Lock(LockModeType.PESSIMISTIC_WRITE) List<Hold> findByUserIdAndStatusInOrderByCreatedDateAsc(Long userId, Collection<Status> statuses)`.

Le verrou sur les réservations n'est pas décoratif : sous `READ COMMITTED`, un
`SELECT … FOR UPDATE` qui attend une promotion concurrente relit la ligne validée et
réévalue le `WHERE` — une `pending` promue entre-temps revient `active`, et part par
le chemin `expireHold` au lieu d'être écrasée en `expired` avec sa copie encore
`on_hold`.

### 3. Refuser prêt et réservation à un compte désactivé

Ajouter à `User` :

```java
// is_active is nullable: a null counts as deactivated, as at sign-in.
public boolean isDeactivated() { return !Boolean.TRUE.equals(isActive); }
```

(L'entité est en accès par champ : la méthode n'est pas mappée. Ne pas la nommer
`isActive…` — Lombok génère déjà `getIsActive`.)

- `BorrowingServiceImpl.createBorrowing` : remplacer `userRepository.findById` par
  `findByIdForShare`, puis `if (user.isDeactivated()) throw new AccountDeactivatedException();`
  **juste après le chargement**, avant les contrôles de copie.
- `HoldServiceImpl.createHold` : idem, juste après le chargement de l'élève.

Pourquoi `FOR SHARE` : la clé étrangère de l'`INSERT` ne prend qu'un `FOR KEY SHARE`
sur `users`, compatible avec la mise à jour de `is_active` ; sans verrou explicite,
une désactivation validée entre la lecture et l'insertion laisse passer le prêt.
`FOR SHARE` est incompatible avec le `FOR (NO KEY) UPDATE` de l'étape 5 : l'un
attend l'autre et relit l'état validé. Deux prêts simultanés pour le même élève ne
se gênent pas (`FOR SHARE` contre `FOR SHARE`). Les deux chemins prennent le verrou du
compte **en premier**, avant toute écriture qui verrouille une copie : pas
d'interblocage.

### 4. `HoldService.expireAllOf`

```java
// HoldService
int expireAllOf(Long userId);
```

Dans `HoldServiceImpl`, `@Transactional(propagation = Propagation.MANDATORY)` (comme
`cancelHoldsLeftWithoutCopy` : l'expiration ne doit pas survivre à une désactivation
annulée) :

1. charger avec verrou les réservations `pending` et `active` du compte
   (`findByUserIdAndStatusInOrderByCreatedDateAsc`) ;
2. passer les `pending` à `expired`, `saveAllAndFlush` ;
3. pour chaque `active`, appeler `expireHold(hold.getId())` — l'entité est déjà dans le
   contexte, `findById` la renvoie, et chaque appel fait son propre flush + refresh +
   promotion avant le suivant ;
4. journaliser et renvoyer le nombre.

Les `pending` d'abord : un élève n'a qu'une réservation par livre, donc une promotion
ne peut pas viser une autre de ses réservations, mais ainsi aucune ne reste `pending`
au moment où une copie est remise en file. `expireHold` reste inchangé :
`HoldExpirationScheduler` continue de l'appeler hors transaction, chaque appel avec sa
propre transaction.

### 5. Service : désactiver, réactiver, aperçu

DTO `server/src/main/java/net/booksnap/domain/user/api/dto/DeactivationPreviewResponse.java` :

```java
public record DeactivationPreviewResponse(List<LoanInProgress> loansInProgress, long holdsToExpire) {
    public record LoanInProgress(Long borrowingId, String title, String identificationCode,
                                 LocalDate endDate, boolean late) {}
}
```

`late` = `status == Status.overdue`, la règle de `borrowing-view` (le statut est posé
chaque nuit par `OverdueBorrowingScheduler`).

`UserService` / `UserServiceImpl` — injecter `BorrowingRepository`, `HoldRepository`,
`HoldService` (pas de cycle : `HoldServiceImpl` dépend de `UserRepository`, pas de
`UserService`).

- `@Transactional UserResponse deactivate(Long id)` :
  `findByIdForUpdate` → `UserNotFoundException` ; si `user.isDeactivated()` → renvoyer
  `toResponse(user)` sans rien écrire ; si
  `borrowingRepository.existsByUserIdAndStatusIn(id, Status.ACTIVE)` →
  `AccountHasLoansInProgressException` ; `setIsActive(false)`, `saveAndFlush` (le
  `@DynamicUpdate` de `User` n'écrit que `is_active`) ;
  `holdService.expireAllOf(id)` ; log ; `toResponse(saved)`.
- `@Transactional UserResponse reactivate(Long id)` : `findById` → 404 ; si déjà actif,
  renvoyer tel quel ; sinon `setIsActive(true)`, `saveAndFlush`. Ne touche à aucune
  réservation.
- `@Transactional(readOnly = true) DeactivationPreviewResponse getDeactivationPreview(Long id)` :
  404 si inconnu ; `findByUserIdAndStatusInOrderByEndDateAsc(id, Status.ACTIVE)` et
  `countByUserIdAndStatusIn(id, List.of(pending, active))`.

Le contrôle des emprunts **après** le verrou du compte : sinon un prêt validé entre
le contrôle et le verrou passe. Le contrôle, l'écriture et l'expiration sont dans la
même transaction ; `toResponse` passe par `existsByUserIdAndProvider` (sinon
`hasPassword` serait faux, cf. NOTES).

### 6. Contrôleur

`UserController` :

```java
@PostMapping("/{id}/deactivate")
public UserResponse deactivate(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser caller)

@PostMapping("/{id}/reactivate")
public UserResponse reactivate(@PathVariable Long id)

@GetMapping("/{id}/deactivation-preview")
public DeactivationPreviewResponse getDeactivationPreview(@PathVariable Long id)
```

`deactivate` : refus de soi-même d'abord (`caller != null && caller.getId().equals(id)`,
comme `changeRole`), puis le service, puis `sessionInvalidator.invalidateAllOf(id)`
**après** son retour — donc après la validation, jamais sur un refus. Appelée à chaque
désactivation réussie, même sans changement : sur un compte déjà désactivé il n'y a
rien à fermer, et cela ferme aussi une session ouverte avant un `is_active = false`
posé dans `psql`.

### 7. `SecurityConfig` et matrice

Dans le bloc `--- Users ---` :

```java
.requestMatchers(HttpMethod.GET, "/api/v1/users/*/deactivation-preview").hasRole(ADMIN)
.requestMatchers(HttpMethod.POST, "/api/v1/users/*/deactivate").hasRole(ADMIN)
.requestMatchers(HttpMethod.POST, "/api/v1/users/*/reactivate").hasRole(ADMIN)
```

Indispensable : `GET /api/v1/users/*` ne couvre qu'un segment, et la règle de repli
est `anyRequest().authenticated()` — sans ces lignes, un élève connecté désactive
n'importe qui. Les trois lignes de `ApiAuthorizationMatrixTest` sont dans la carte des
tests (test existant modifié par le test-writer).

### 8. Bruno

`server/API/UserController/` : `getDeactivationPreview.bru` (seq 8),
`deactivateUser.bru` (seq 9), `reactivateUser.bru` (seq 10), sur le modèle de
`changeRole.bru` (en-tête `X-XSRF-TOKEN` pour les `POST`, bloc `docs` avec les codes
de réponse et l'effet sur les sessions et les réservations).

### 9. Front : API

`web/src/api/user.js` : `getDeactivationPreview(id)`, `deactivateUser(id)`,
`reactivateUser(id)`, sur le modèle de `changeUserRole` (`Error` avec `error.status`,
message du corps s'il existe). Les deux `POST` passent par `apiFetch`, qui ajoute le
jeton CSRF.

### 10. Front : le nom affiché

`web/src/features/user/account-name.js` exporte `accountName(account)` — prénom +
nom, ou l'email — repris du getter `_name` de `role-modal-bks`, que l'on fait pointer
dessus. « {Name} comme dans US-04 » devient ainsi une seule règle.

### 11. Front : `deactivate-modal-bks`

`web/src/features/user/deactivate-modal-bks/deactivate-modal-bks.js` + `-styles.js`
(styles : partir de `role-modal-bks-styles.js`, `sharedStyles` en premier). Propriétés
`open`, `account`. Structure de `mark-lost-modal-bks` : à l'ouverture
(`willUpdate` sur `open`), réinitialiser puis charger l'aperçu, en ignorant une
réponse arrivée après fermeture ou réouverture (compteur de requête).

- aperçu en cours : titre, bouton « Deactivate » désactivé ;
- `loansInProgress` vide : « {Name} will be signed out and will no longer be able to
  sign in. », « Holds that will expire: {m}. », « Deactivate » + « Cancel » ;
- `loansInProgress` non vide : le texte du refus, une liste (titre, code, échéance
  `formatDate`, « Late » si `late`), « Close » seul ;
- « Deactivate » : `deactivateUser`, puis événement `account-deactivated` (bubbles,
  composed) et fermeture ; en échec : « The account could not be deactivated. » ;
- sur un `409` du `POST` (un prêt enregistré pendant la confirmation), recharger
  l'aperçu, ce qui bascule sur la vue de refus ; si l'aperçu ne se charge pas, afficher
  « The account could not be deactivated. » avec « Cancel » seul (décision de la spec
  du 2026-12-10).

### 12. Front : `reactivate-modal-bks`

`web/src/features/user/reactivate-modal-bks/` : « Reactivate account »,
« {Name} will be able to sign in again. Expired holds are not restored. »,
« Reactivate » + « Cancel » ; `reactivateUser`, événement `account-reactivated` ;
en échec « The account could not be reactivated. ». Même garde
d'`_attempt` que `role-modal-bks` contre une réponse qui arrive après fermeture.

### 13. Front : menu et branchement dans `users-view`

`web/src/views/users-view/users-view.js` :

- importer les deux modales ; états `_deactivating`, `_reactivating` ;
- dans `_rowTpl`, dans le bloc déjà réservé aux autres lignes que la sienne
  (`user.id !== getAuthenticatedUser()?.id`), ajouter `deactivate` si `user.active`,
  sinon `reactivate`. Icônes : deux constantes de chemin SVG Material Symbols
  (`person_off`, `person_check`, viewBox `0 -960 960 960` comme les autres) ;
- `_handleDropdownAction` : `case 'deactivate'` / `case 'reactivate'` ;
- monter les deux modales à côté de `role-modal-bks`, `@modal-close` remet l'état à
  `null`, `@account-deactivated` / `@account-reactivated` relancent `listTask.run()`.

Ne pas remettre `overflow: hidden` sur le tableau (NOTES) : le menu a maintenant trois
entrées et la dernière ligne serait rognée.

### 14. Règles métier

`docs/business-rules/REGLES-METIER-ACCES.md` §6 : la ligne « Désactivé » du tableau
(connexion refusée, sessions fermées, plus de prêt ni de réservation, historique
conservé, réservations `pending`/`active` expirées) et le paragraphe final, remplacé
par : désactiver est refusé tant que le compte a un emprunt en cours (`borrowed` ou
`overdue`) — chaque livre est d'abord rendu ou son emprunt marqué perdu ; réactiver ne
rend pas les réservations expirées. En français.

### 15. Vérifier

`cd server && ./mvnw -q test` ; backend démarré une fois (`ddl-auto=validate`,
aucune migration) ; `npm run lint` dans `web/` (juger sur les fichiers de la story,
cf. NOTES) ; `npm run test:e2e` dans `web/` après `ss -ltnp | grep -E ':(5180|8180)'`,
et sans build concurrent dans `server/`.

---

## Traçabilité des critères

| Critère de la spec | Étape |
|---|---|
| `POST …/deactivate` et `…/reactivate` : 200, 403 soi-même, 404, 409 emprunts, `ADMIN` | 1, 2, 5, 6, 7 |
| Lecture des emprunts en cours et du nombre de réservations, `ADMIN` | 2, 5, 6, 7 |
| Contrôle, statut, expiration dans une transaction ; sessions fermées après validation | 2, 4, 5, 6 |
| Réservation `active` expirée par le chemin de `expireHold`, pas en masse | 4 |
| `POST /borrowings` et `POST /holds` → 409 pour un compte désactivé | 1, 3 |
| Règles dans `SecurityConfig` et `ApiAuthorizationMatrixTest` `ADMIN_ONLY` | 7 (+ test existant modifié) |
| Textes de l'interface | 10, 11, 12, 13 |
| Règles accès §6 réécrites | 14 |
| Un `.bru` par endpoint | 8 |
| Critères permanents | 15 ; aucune migration |

Les verrous des étapes 2 et 3 ne servent aucun critère nommé : ils rendent vrai, sous
concurrence, le point de vigilance « le refus doit être vérifié côté serveur, au moment
de désactiver ». Ce n'est pas de la portée en plus.

---

## Où ça risque de casser

- **Étape 7 oubliée** : tous les tests passent sauf la matrice, et en production un
  élève désactive un administrateur. C'est la ligne de la matrice qui le voit, rien
  d'autre.
- **Étape 4, ordre des flushs** : si l'on regroupe les `active` dans un
  `saveAllAndFlush` puis qu'on promeut, le trigger libère les copies mais
  `promoteNextPendingHold` lit des copies périmées (`on_hold`) et ne promeut rien ; le
  scénario « une copie mise de côté passe au suivant » échoue avec la réservation du
  suivant restée `pending`, sans erreur.
- **Étape 4, `expireHold` sur une `pending`** : renvoie `false` sans rien faire ; le
  scénario « une réservation en attente expire » échoue avec la réservation `pending`.
- **Tests d'intégration sans flush/clear** : un `User` ou une `Copy` en cache entre
  deux requêtes MockMvc fait voir `is_active = true` ou une copie `on_hold` déjà
  libérée ; symptôme : assertion fausse alors que la base est juste.
- **Étape 6 avec un principal `null`** : sans `caller != null`, la matrice et tous les
  tests `user("…").roles("ADMIN")` répondent `500`.
- **E2E, comptes laissés désactivés** : sans l'`afterEach`, l'échec n'apparaît pas
  dans ce fichier mais dans les suivants (connexion de Clara ou Bob refusée dans
  `edit-account.spec.js`, `holds.spec.js`).
- **E2E, emprunts hérités de Clara** : sans le `beforeEach`, « la confirmation
  annonce… » affiche la vue de refus avec deux livres d'`archive-view.spec.js`.
- **Course restante, non fermée par ce plan** : `promoteNextPendingHold` lit la tête
  de file sans verrou. Une promotion (retour au comptoir) qui a lu une réservation
  `pending` du compte juste avant la désactivation, puis attend le verrou de ligne,
  écrit `active` par-dessus l'`expired` une fois la désactivation validée. Fenêtre
  très étroite, et même course que celle qui existe déjà entre retour et
  `HoldExpirationScheduler` ; la corriger touche le retour, hors de cette story.
- **Modale de prêt ouverte sur Clara pendant qu'on la désactive** : le `409` du prêt
  est lu par `loan-modal-bks` comme « copie empruntée entre-temps » (tout 409). Message
  faux mais geste bien refusé ; hors spec.

---

## Problèmes trouvés dans la spec

Aucun. Les deux états de la modale « Deactivate account » sans texte (refus `409` après
une confirmation sans emprunt, aperçu impossible à charger), signalés à la première
version du plan, sont tranchés dans la spec (« Décisions et non-objectifs »,
2026-12-10) ; l'étape 11 les applique.
