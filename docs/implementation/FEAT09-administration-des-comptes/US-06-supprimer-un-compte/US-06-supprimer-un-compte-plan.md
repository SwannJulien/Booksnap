# US-06 — Plan d'implémentation

[← Spec](US-06-supprimer-un-compte-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin à travers le
> code tel qu'il était le 2026-12-10, et peut être supprimé une fois la story livrée.

## État des lieux

Rien de la suppression n'existe :

- `UserController` (`server/src/main/java/net/booksnap/domain/user/api/UserController.java`)
  n'a aucun `@DeleteMapping` ; `SecurityConfig` n'a aucune règle `DELETE /api/v1/users/*`
  (la requête tomberait dans `anyRequest().authenticated()`, ouverte à tout compte connecté —
  cf. `NOTES.md`).
- `UserResponse` (`…/user/api/dto/UserResponse.java`) porte `hasPassword` mais rien qui dise
  si le compte est supprimable. Il est construit à trois endroits de `UserServiceImpl` :
  `getUsers` (avec `findUserIdsWithProvider` groupé par page), `createUser`, et `toResponse`.
  Trois tests construisent le record à la main (`UserControllerUpdateTest`,
  `UserControllerRoleTest`, `UserControllerDeactivationTest`, helper `account()`).
- `notification` n'a **aucune entité JPA** et aucun code ne l'écrit
  (`HoldServiceImpl` l. 160 : `TODO: notify the user`). La lire demande du SQL natif.
- `auth_identity_user_id_fkey` ne cascade pas, `borrowing_user_id_fkey` cascade
  (`\d users` vérifié sur la base de dev). Aucun trigger sur `users`.
- Verrous existants : `UserRepository.findByIdForUpdate` (`@Lock(PESSIMISTIC_WRITE)`) et
  `findByIdForShare` (`PESSIMISTIC_READ`, pris par `BorrowingServiceImpl.createBorrowing` et
  `HoldServiceImpl.createHold` avant d'écrire). Hibernate 6.6 traduit `PESSIMISTIC_WRITE`
  en **`for no key update`** sur PostgreSQL (`PostgreSQLSqlAstTranslator.getForUpdate`,
  lu dans `hibernate-core-6.6.11.Final.jar`), pas en `for update`.
- Front : `users-view` construit le menu de ligne dans `_rowTpl` ; les gestes sur un autre
  compte que le sien sont dans le bloc `user.id !== getAuthenticatedUser()?.id`.
  `reactivate-modal-bks` est le modèle le plus proche (modale de confirmation sans données
  à charger, `accountName`, garde `_attempt`). `dropdown-bks` accepte `class` sur une option
  (`dropdown-item-danger`, utilisé par `copy-table-bks` pour « Delete copy »).
- e2e : `create-account.spec.js` crée et nettoie déjà `lea.moreau@example.com` et
  `paul.girard@example.com` (`afterEach` : `auth_identity` puis `users`). Le chemin de
  connexion affiche `Email or password is incorrect.` (`login-view.js`,
  `INVALID_CREDENTIALS_MESSAGE`).

---

## Choix de conception

- **Le verrou de suppression est un `SELECT … FOR UPDATE` natif, pas
  `findByIdForUpdate`** — rejeté : réutiliser `findByIdForUpdate`, parce qu'il émet
  `for no key update`, qui **ne bloque pas** le `FOR KEY SHARE` que prend la clé étrangère
  d'un `INSERT INTO borrowing`. Un emprunt inséré sans passer par `findByIdForShare`
  (psql, un script, un futur chemin de code) pourrait alors se glisser entre le contrôle et le
  `DELETE` : le `DELETE` attendrait sa validation puis l'effacerait par la cascade, sans
  erreur. Avec `FOR UPDATE`, cet insert attend la fin de la suppression puis échoue sur la clé
  étrangère. Contre le code actuel (qui prend toujours `FOR SHARE`), les deux verrous suffisent ;
  seul `FOR UPDATE` tient « ne peut jamais retirer une ligne de `borrowing` » sans dépendre
  de cette discipline. Autre alternative rejetée : une migration `V17` qui retire
  `ON DELETE CASCADE` de `borrowing_user_id_fkey` — garantie la plus forte, mais la portée de
  la spec est back + front, et c'est un changement de schéma que la spec ne demande pas
  (à proposer au backlog si voulu). Revenir dessus coûte : une requête. Stories suivantes :
  aucune (US-06 est la dernière de la feature).

---

## Carte des tests

_Autonome : le build la remet seule à l'agent qui écrit les tests ; il ne lit pas les étapes._

Entrées créées par cette story, telles que les tests doivent les appeler :

- `DELETE /api/v1/users/{id}` → `204` sans corps ; `403` `ApiError`
  `"You cannot delete your own account."` si `{id}` est l'id du principal ; `404` `ApiError`
  compte inconnu ; `409` `ApiError`
  `"This account has been used and cannot be deleted. Deactivate it instead."` ; `403` pour
  `LIBRARIAN` et `USER` (filtre de sécurité).
- Champ booléen **`deletable`** ajouté à chaque compte renvoyé par `GET /api/v1/users`,
  `GET /api/v1/users/{id}` (et les autres réponses `UserResponse`). Vrai ssi `last_login` est
  nul et qu'aucune ligne de `borrowing`, `hold`, `notification` ne référence le compte.
- `UserResponse` (record Java) gagne un **dernier** composant `boolean deletable`, après
  `hasPassword`.
- Front : entrée de menu `Delete` (`role="menuitem"`) dans le menu « More actions » de la ligne,
  seulement si `deletable` ; modale `<delete-account-modal-bks>` avec un `h2`
  « Delete account », le texte « {Name} has never been used. The account will be removed for
  good. » ({Name} = prénom + nom, ou l'email s'il n'a pas de nom), boutons « Delete » et
  « Cancel » ; message d'échec « The account could not be deleted. ».

Sauf mention contraire, les tests back vont dans un **nouveau**
`server/src/test/java/net/booksnap/domain/user/api/AccountDeletionTest.java`
(`@SpringBootTest` + `@AutoConfigureMockMvc` + `@Transactional`, tout est annulé ; modèle :
`AccountDeactivationTest` — helpers `createStudent()` par `jdbcTemplate` avec un email
`us06-<uuid>@example.com`, `createBook()`, `borrow()`, `afterWrite()` (flush + clear entre deux
« requêtes »), `json()`, `admin()`, `as()`). Les tests e2e vont dans un **nouveau**
`web/test/e2e/delete-account.spec.js` (modèle : `deactivate-account.spec.js` et
`create-account.spec.js` — `signIn`, `ACCOUNTS`, `queryE2eDb`, `searchBox`, `accountRows`,
`findAccountRow`, `openRowMenu`, `menuItem`, `statusFilter`). Un `afterEach` supprime les
comptes que le fichier a créés : `DELETE FROM auth_identity WHERE user_id IN (SELECT id FROM
users WHERE email IN (…)); DELETE FROM users WHERE email IN (…)` (même requête que
`create-account.spec.js`), et retire ce qu'il a ajouté aux comptes de fixture.

| Scénario | Niveau | Fichier de test | Pilote | Préparation |
|---|---|---|---|---|
| l'administrateur supprime un compte créé par erreur | end-to-end | `web/test/e2e/delete-account.spec.js` | `/users` : recherche par email, « More actions » de la ligne de Léa, menuitem « Delete », modale `delete-account-modal-bks` (texte exact), bouton « Delete » ; puis `select[name=status]` (combobox « Status ») sur « Active », « Deactivated » et « All statuses » | Alice (`ACCOUNTS.admin`) via `signIn`. Léa Moreau (`lea.moreau@example.com`, élève, KS-2) créée par « New account » dans l'UI ou par `POST /api/v1/users` avec la session de la page (`csrfToken`). Vérifier aussi `SELECT count(*) FROM users WHERE email = 'lea.moreau@example.com'` = 0 |
| l'email d'un compte supprimé redevient libre | back integration | `AccountDeletionTest.java` | `DELETE /api/v1/users/{id}` en admin, puis `POST /api/v1/users` avec le même email | Élève inséré par `jdbcTemplate` (sans `last_login`). Attendu : `204` puis `201` |
| un membre du personnel jamais connecté est supprimable, avec son mot de passe | end-to-end | `web/test/e2e/delete-account.spec.js` | « New account » rôle « Librarian » Paul Girard → lire le mot de passe temporaire dans `code` → « Delete » sur sa ligne → « Delete » ; puis, dans un nouveau contexte (`browser.newContext()`), `/login` : remplir `#email`, `#password` avec ce mot de passe, « Sign in » | Alice via `signIn`. `signIn` tape toujours `E2E_PASSWORD` : remplir le formulaire à la main. Attendu : alerte « Email or password is incorrect. », et en base 0 ligne `users` et 0 ligne `auth_identity` pour cet email |
| "Delete" n'est proposé que pour un compte qui n'a jamais servi | end-to-end | `web/test/e2e/delete-account.spec.js` | `/users` : « More actions » de chaque ligne ; `menuitem` « Delete » visible pour Léa, `toHaveCount(0)` pour Bob, Clara, Daniel | Léa insérée par `queryE2eDb` (`INSERT INTO users (first_name, last_name, email, key_stage) VALUES ('Léa', 'Moreau', 'lea.moreau@example.com', 'ks_2')`). Bob : `UPDATE users SET last_login = now()` sur `bob.johnson@example.com`. Clara : un emprunt rendu par `borrowAndReturn(page, copyId)` après `createBook(page, 'US-06')` (`support/lifecycle-fixtures.js`). Daniel (`daniel.smith@example.com`) : une réservation `expired` insérée par `queryE2eDb` sur un livre de Preschool (id 1), sans copie, supprimée en `afterEach` |
| "Delete" n'est proposé que pour un compte qui n'a jamais servi | back integration | `AccountDeletionTest.java` | `GET /api/v1/users?q=<email>&status=all` en admin, `$.data[0].deletable` | Un compte par cas, inséré par `jdbcTemplate` : jamais servi → `true` ; `last_login = now()` → `false` ; un emprunt rendu (`createBook`, `borrow`, `POST /api/v1/borrowings/{id}/return`) → `false` ; une réservation `expired` insérée en SQL → `false`. Chaque compte n'a **que** la raison testée |
| l'API refuse de supprimer un compte qui a servi | back integration | `AccountDeletionTest.java` | `DELETE /api/v1/users/{id}` en admin | Un élève inséré par cas (7 exemples, `@ParameterizedTest` ou un test par exemple, le titre du scénario suivi de l'exemple entre crochets comme dans `AccountDeactivationTest`) : `UPDATE users SET last_login = now()` ; emprunt `borrowed` (`borrow`) ; emprunt rendu ; hold `pending` et hold `expired` insérés en SQL (modèle `insertPendingHold`) ; `INSERT INTO notification (user_id, type) VALUES (?, 'hold_ready')`. Attendu : `409`, `$.message` exact, puis après `afterWrite()` : la ligne `users`, et le nombre de lignes `borrowing`, `hold`, `notification` du compte inchangés |
| un compte désactivé jamais servi est supprimable | end-to-end | `web/test/e2e/delete-account.spec.js` | `/users`, combobox « Status » sur « Deactivated », ligne de Léa, menuitem « Delete », « Delete » | Léa insérée par `queryE2eDb` avec `is_active = false`. Attendu : la ligne disparaît, `SELECT count(*) FROM users WHERE email = 'lea.moreau@example.com'` = 0 |
| abandonner la suppression | end-to-end | `web/test/e2e/delete-account.spec.js` | menuitem « Delete » sur Léa, bouton « Cancel » de la modale | Léa insérée par `queryE2eDb`. Attendu : le titre « Delete account » disparaît, la ligne de Léa est toujours là, le compte existe en base |
| l'administrateur ne peut pas supprimer son propre compte | back integration | `AccountDeletionTest.java` | `DELETE /api/v1/users/{id}` avec `user(new AuthenticatedUser(account, "$2a$10$irrelevant"))` où `account.getId()` = `{id}` | Un compte `admin` inséré en SQL, **jamais servi** (pour que seul le refus « son propre compte » puisse répondre). Modèle : `UserTest.anAdministratorCannotChangeTheirOwnRole`. Attendu : `403`, `$.message` = `"You cannot delete your own account."`, le compte existe toujours. `user("…").roles(…)` ne convient pas : le principal serait `null` |
| un compte inconnu | back integration | `AccountDeletionTest.java` | `DELETE /api/v1/users/999999999` en admin | Aucune. Attendu : `404` |
| seul l'administrateur supprime | back integration | `AccountDeletionTest.java` | `DELETE /api/v1/users/{id}` avec `as(…, "LIBRARIAN")` puis `as(…, "USER")` | Un élève jamais servi inséré en SQL. Attendu : `403` et le compte existe toujours |
| seul l'administrateur supprime | back integration | `server/src/test/java/net/booksnap/config/ApiAuthorizationMatrixTest.java` | ligne `Arguments.of(HttpMethod.DELETE, "/api/v1/users/" + ABSENT_ID, ADMIN_ONLY)` dans `permissionMatrix()` | Celle du fichier |

Nommage : `@DisplayName("US-06: <titre anglais du scénario>")` / `test('US-06: …')`, par
exemple `US-06: the administrator deletes an account created by mistake`.

### Tests existants que cette story change

| Test | Affirme aujourd'hui | Remplacé par |
|---|---|---|
| `server/src/test/java/net/booksnap/domain/user/api/UserControllerUpdateTest.java` — helper `account()` | construit `new UserResponse(…)` à 11 arguments ; ne compilera plus quand le record gagne `deletable` | aucun scénario : ajouter `false` en dernier argument |
| `server/src/test/java/net/booksnap/domain/user/api/UserControllerRoleTest.java` — helper `account()` | idem | idem |
| `server/src/test/java/net/booksnap/domain/user/api/UserControllerDeactivationTest.java` — helper `account()` | idem | idem |
| `server/src/test/java/net/booksnap/config/ApiAuthorizationMatrixTest.java` — `permissionMatrix()` | n'a pas de ligne `DELETE /api/v1/users/*` | « seul l'administrateur supprime » (ligne ajoutée, rien de retiré) |

### Non automatisé

Aucun.

---

## Étapes

### 1. L'exception « compte qui a servi »

Créer `server/src/main/java/net/booksnap/exception/user/AccountUsedException.java`, sur le
modèle de `AccountHasLoansInProgressException` (message fixe
`"This account has been used and cannot be deleted. Deactivate it instead."`), et son
`@ExceptionHandler` dans `GlobalExceptionHandler` → `409`, copie de
`handleAccountHasLoansInProgress`.

### 2. Les requêtes du dépôt

`UserRepository` :

```java
// FOR UPDATE, not the FOR NO KEY UPDATE that @Lock(PESSIMISTIC_WRITE) gives: only it
// blocks the FOR KEY SHARE of a borrowing insert, which would otherwise be cascaded away.
@Query(value = "SELECT id FROM users WHERE id = :id FOR UPDATE", nativeQuery = true)
Optional<Long> lockForDeletion(@Param("id") Long id);

@Query(value = """
        SELECT u.id FROM users u
        WHERE u.id IN (:ids)
          AND (u.last_login IS NOT NULL
            OR EXISTS (SELECT 1 FROM borrowing b WHERE b.user_id = u.id)
            OR EXISTS (SELECT 1 FROM hold h WHERE h.user_id = u.id)
            OR EXISTS (SELECT 1 FROM notification n WHERE n.user_id = u.id))
        """, nativeQuery = true)
Set<Long> findUsedIds(@Param("ids") Collection<Long> ids);

@Modifying
@Query("DELETE FROM User u WHERE u.id = :id")
int deleteUnusedAccount(@Param("id") Long id);
```

`AuthIdentityRepository` : `@Modifying @Query("DELETE FROM AuthIdentity a WHERE a.user.id =
:userId") int deleteAllOfUser(@Param("userId") Long userId);`

Natif pour `findUsedIds` parce que `notification` n'a pas d'entité. La requête ne lit pas
`lifecycle_event` (spec, Points de vigilance). Les commentaires du verrou sont en anglais et
disent le *pourquoi* ; pas de Javadoc sur les autres.

### 3. `deletable` dans la lecture d'un compte

- `UserResponse` : composant `boolean deletable` en dernier ; `from(User user, boolean
  hasPassword, boolean deletable)`.
- `UserServiceImpl.getUsers` : à côté de `withPassword`, `Set<Long> used =
  userRepository.findUsedIds(ids)` sur les mêmes ids de page, sous la même garde
  `page.isEmpty()` (un `IN ()` vide est une erreur SQL) ; `deletable = !used.contains(id)`.
  Une requête par page, pas par ligne.
- `UserServiceImpl.toResponse` : `findUsedIds(List.of(user.getId())).isEmpty()`. Sert
  `getUser`, `updateUser`, `changeRole`, `deactivate`, `reactivate`.
- `UserServiceImpl.createUser` : `UserResponse.from(saved, temporaryPassword != null, true)` —
  un compte qui vient d'être créé n'a ni connexion ni donnée.

À partir d'ici, les trois helpers `account()` des tests de contrôleur ne compilent plus
jusqu'à ce que le test-writer les ait mis à jour (carte des tests). C'est attendu.

### 4. Le service de suppression

`UserService.deleteUser(Long id)` ; implémentation `@Transactional` dans `UserServiceImpl` :

1. `userRepository.lockForDeletion(id)` → `UserNotFoundException(id)` si vide ;
2. `findUsedIds(List.of(id))` non vide → `AccountUsedException` ;
3. `authIdentityRepository.deleteAllOfUser(id)` ;
4. `userRepository.deleteUnusedAccount(id)` ;
5. `log.info("Account {} deleted", id)`.

L'ordre 3 → 4 est obligatoire : `auth_identity_user_id_fkey` ne cascade pas, et une
suppression de `users` d'abord remonte en `500` (violation de clé étrangère). Les deux sont
des `DELETE` en masse, exécutés dans l'ordre d'appel ; ne pas les remplacer par
`deleteById` / `delete(entity)` sans `flush()` explicite entre les deux, car Hibernate
pourrait alors ordonner les suppressions autrement. Le contrôle (2) vient **après** le verrou
(1) : en `READ COMMITTED`, chaque requête relit ce qui a été validé, donc un emprunt validé
pendant l'attente du verrou est vu. Aucune session à fermer : un compte qui ne s'est jamais
connecté n'en a pas.

### 5. L'endpoint et sa règle d'accès

`UserController` :

```java
@DeleteMapping("/{id}")
@ResponseStatus(HttpStatus.NO_CONTENT)
public void deleteUser(@PathVariable Long id, @AuthenticationPrincipal AuthenticatedUser caller)
```

Refus `OwnAccountActionRefusedException("You cannot delete your own account.")` si
`caller != null && caller.getId().equals(id)`, **avant** l'appel au service, exactement comme
`deactivate` (le principal est `null` sous `user("…").roles(…)` dans la matrice et `UserTest`).

`SecurityConfig`, bloc `--- Users ---` :
`.requestMatchers(HttpMethod.DELETE, "/api/v1/users/*").hasRole(ADMIN)`.

### 6. Bruno

`server/API/UserController/deleteUser.bru`, `seq: 11`, bloc `delete { url:
{{vipa}}/api/v1/users/1 … }`, en-tête `X-XSRF-TOKEN: {{csrfToken}}`, `docs` sur le modèle de
`deactivateUser.bru` (admin only ; 204 ; 403 propre compte ; 404 ; 409 avec le message ;
supprime aussi l'identité `local`).

### 7. L'appel côté front

`web/src/api/user.js` : `deleteUser(id)`, `DELETE ${API_BASE_URL}${API_ROUTES.USERS}/${id}` ;
en cas d'échec, même forme que `deactivateUser` (`error.status`, message du corps) ; en
succès, **ne pas** appeler `response.json()` (`204`, corps vide). Ajouter `deletable` à la
liste des champs dans le commentaire de `getUsers`.

### 8. La modale `delete-account-modal-bks`

`web/src/features/user/delete-account-modal-bks/delete-account-modal-bks.js` et
`delete-account-modal-bks-styles.js`, calqués sur `reactivate-modal-bks` (propriétés `open`,
`account`, `_error`, `_submitting`, `_attempt` ; `willUpdate` qui remet l'état à zéro à
l'ouverture ; styles copiés). Textes de la spec (critère 5) ; `accountName(this.account)`
pour {Name} ; bouton « Delete » en `variant="danger"`. En succès, émettre `account-deleted`
(bubbling, composed) puis `modal-close` ; en échec, afficher « The account could not be
deleted. ». Nom `delete-account-…` et non `delete-modal-…` : `delete-book-modal-bks` et
`delete-copy-modal-bks` existent déjà.

### 9. Le menu de « Users »

`web/src/views/users-view/users-view.js` :

- importer la modale ; état `_deleting` (null par défaut) ;
- dans `_rowTpl`, à l'intérieur du bloc `user.id !== getAuthenticatedUser()?.id`, après
  Deactivate/Reactivate : `if (user.deletable) actions.push({ action: 'delete', data: user,
  path: DELETE_ICON_PATH, label: 'Delete', class: 'dropdown-item-danger' })`.
  `DELETE_ICON_PATH` = la corbeille de `copy-table-bks` (« Delete copy ») ;
- `case 'delete': this._deleting = data;` dans `_handleDropdownAction` ;
- `<delete-account-modal-bks .account=${this._deleting} ?open=${!!this._deleting}
  @modal-close=… @account-deleted=${() => this.listTask.run()}>`.

Ne pas remettre `overflow: hidden` sur le tableau (`NOTES.md`) : le menu de la dernière ligne
compte maintenant jusqu'à quatre entrées.

### 10. Les documents de règles

- `docs/business-rules/REGLES-METIER-ACCES.md` §6 : après le paragraphe « Un utilisateur ne
  doit jamais être supprimé physiquement… », l'exception du compte qui n'a jamais servi
  (_Unused account_ : jamais connecté, aucun emprunt, réservation ni notification), seul
  supprimable, par l'administrateur, avec son identité `local`.
- `docs/implementation/authentication-system/DECISIONS-MULTI-UTILISATEUR.md` §4, ligne
  « Suppression d'un utilisateur » : préciser « sauf un compte qui n'a jamais servi
  (FEAT09 US-06) ».

En français, comme le reste de `docs/`.

### 11. Vérifier

Depuis `server/` : `./mvnw -q test` (base de dev démarrée) ; démarrer le backend une fois
(`ddl-auto=validate`, aucune migration ajoutée). Dans `web/` : `npm run lint` (juger les
fichiers de la story, cf. `NOTES.md` sur Prettier), puis `npm run test:e2e` après avoir
vérifié que `:5180` et `:8180` sont libres et qu'aucun build ne tourne dans `server/`.

---

## Correspondance des critères d'acceptation

| Critère de la spec | Étape |
|---|---|
| `DELETE /api/v1/users/{id}` → 204 / 403 / 404 / 409, ADMIN seulement | 1, 4, 5 |
| La lecture d'un compte indique s'il est supprimable ; le serveur revérifie | 3, 4 |
| Vérification et suppression dans une même transaction ; jamais une ligne de `borrowing` | 2, 4 |
| Règle dans `SecurityConfig`, ligne `ADMIN_ONLY` dans `ApiAuthorizationMatrixTest` | 5 (règle) ; la ligne de matrice est écrite par le test-writer (carte des tests) |
| Textes de l'interface | 8, 9 |
| Règles accès §6 et décisions §4 mentionnent l'exception | 10 |
| `.bru` de suppression | 6 |
| Chaque scénario a un test `US-06: …` | carte des tests |
| Toute la suite passe, `npm run test:e2e` compris | 11 |
| `npm run lint` sans nouvelle erreur | 7, 8, 9, 11 |
| Un nouvel endpoint a son `.bru` | 6 |
| Aucune migration appliquée n'est modifiée | aucune migration (étapes 1-10) |
| Le backend démarre avec `ddl-auto=validate` | 11 |
| Commentaires en anglais, réduits | 2, 4, 5, 8, 9 |

Aucune étape sans critère.

---

## Là où ça risque de casser

- **Étape 4, ordre des suppressions** : une `DataIntegrityViolationException` sur
  `auth_identity_user_id_fkey` qui sort en `500` (« Internal server error ») sur le scénario
  du bibliothécaire Paul — c'est l'identité supprimée après le compte, ou un `delete(entity)`
  non flushé.
- **Étape 3, page vide** : `findUsedIds` appelé avec une liste vide → erreur de syntaxe SQL
  `IN ()` et `500` sur « Users » dès qu'une recherche ne trouve rien. La garde
  `page.isEmpty()` de `withPassword` doit couvrir les deux appels.
- **Étape 3, compilation des tests** : `./mvnw -q test` ne compile pas tant que les trois
  helpers `account()` n'ont pas l'argument `deletable` — c'est le test-writer qui les met à
  jour, pas l'implémenteur.
- **Étape 7** : un `response.json()` sur le `204` lève `SyntaxError`, la modale affiche
  « The account could not be deleted. » alors que le compte a bien disparu.
- **Étape 9** : supprimer la seule ligne de la dernière page laisse `page` au-delà de la fin ;
  la liste affiche « No account matches your search. ». Le comportement existe déjà pour
  Deactivate avec le filtre « Active » ; la spec ne demande rien, ne pas l'élargir ici.
- **e2e** : Frank Brown, Grace Taylor, Henry Anderson et Isla Thomas sont « jamais servis »
  dans `booksnap_e2e` et voient donc « Delete » ; un test qui en supprime un casse les specs
  suivantes. Les tests ne suppriment que les comptes qu'ils créent.
- **Course résiduelle, hors spec** : une première connexion simultanée à la suppression.
  `AuthController.recordLastLogin` fait `findById` puis `save` sans verrou ; si la suppression
  valide entre les deux, le `merge` d'une ligne disparue échoue (Hibernate 6.6 lève une
  `OptimisticLockException` là où les versions antérieures réinséraient — lu dans le guide de
  migration, non vérifié ici), donc une connexion en `500`. La fenêtre est
  minuscule (première connexion du compte à l'instant de sa suppression) et la spec ne la
  couvre pas ; signalé, pas planifié.

---

## Problèmes trouvés dans la spec

Aucun.
