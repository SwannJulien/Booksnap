# US-01 — Plan d'implémentation

[← Spec](US-01-etat-des-lieux-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin à travers le
> code tel qu'il était le 13/12/2026, et peut être supprimé une fois la story livrée.

## État des lieux

**Rien de la story n'existe.**

- `web/src/views/home-view/home-view.js` ne rend qu'un `<h1>Welcome to BookSnap</h1>`,
  pour tous les rôles. Ses styles (`home-view-styles.js`) placent `sharedStyles`
  **en premier** : le piège de `.claude/CLAUDE.md` sur `select` ne s'applique donc
  pas tant que cet ordre est gardé.
- `home-view` est importé de façon statique par `booksnap-app.js` (ligne 18) et
  routé sur `/` par `_protectedRoute(HOME_PATH, 'home-view')` (ligne 80) : session
  exigée, aucun rôle. Le rôle se lit avec `isStaff()` (`web/src/auth-state.js`).
- **Aucun comptage agrégé** côté serveur. Les seuls comptages
  (`CopyRepository.countByBookIdAndLibraryIdAndStatusAndDeletedAtIsNull`,
  `HoldRepository.countByBookIdAndLibraryIdAndStatus`) portent sur un livre.
- **Ce qui sert tel quel** :
  - `GET /api/v1/libraries` (`LibraryController.getLibraries`) est déjà trié par nom
    sans tenir compte de la casse (`LibraryRepository.findAllOrderByNameIgnoreCase`) et
    ouvert au personnel : le sélecteur l'utilise sans changement.
  - `LibraryNotFoundException` est déjà traduite en 404 par
    `GlobalExceptionHandler.handleLibraryNotFound`.
  - Un `?libraryId=abc` non numérique tombe déjà en 400
    (`GlobalExceptionHandler`, `MethodArgumentTypeMismatchException`).
  - `copy.Status.isBorrowable()` (`available`, `damaged`) et `borrowing.Status.ACTIVE`
    (`borrowed`, `overdue`) définissent déjà « on the shelf » et « loan in progress ».
  - Le modèle de vue à charger avec `@lit/task` existe : `archive-view.js` (`Task`,
    `task.render({ pending, complete, error })`, `<spinner-bks>`).
- **Aucun paramètre de bibliothèque optionnel n'existe encore** dans l'API : celui-ci
  sera le premier (`@RequestParam(required = false) Long libraryId`, sur le modèle de
  `status` dans `BorrowingController.getBorrowings`).

**Forme retenue pour l'API.** Un endpoint par section du tableau de bord, sous
`/api/v1/dashboard` : cette story crée `GET /api/v1/dashboard/counters?libraryId=`.
US-02 (retards) et US-03/US-04 (statistiques d'une période) ajouteront leurs propres
endpoints frères, chacun avec le même `libraryId` optionnel. C'est ce que leurs specs
supposent déjà (« les statistiques de livres à l'API », scénario « changer de période ne
change pas les compteurs »), et un endpoint unique obligerait à recharger les compteurs
à chaque changement de période. Le nom évite « overview », réservé au titre à l'écran
par le glossaire.

---

## Choix de conception

Aucun. L'endpoint est nouveau et ne change aucun contrat existant ; tout le reste suit
les modèles du code (`ArchiveController` pour un contrôleur de lecture transverse,
requêtes JPQL dans les repositories existants, `Task` de `archive-view` côté front).

---

## Carte des tests

_Autonome : le test-writer ne lit que cette section et la spec._

**Endpoint créé par la story** : `GET /api/v1/dashboard/counters`, paramètre de requête
optionnel `libraryId` (absent = toutes les bibliothèques ; inconnu = 404). Réponse 200 :

```json
{ "ownedCopies": 5, "copiesOnTheShelf": 3, "loansInProgress": 3,
  "overdueLoans": 1, "holdsInQueue": 2, "holdsReadyForPickup": 1 }
```

**Page créée par la story** (route `/`, composant `home-view`, Shadow DOM ouvert —
les locators Playwright le traversent) :

- personnel : `<h1>Library overview</h1>` ; un `<select>` étiqueté « Library »
  (`page.getByLabel('Library', { exact: true })`), première option « All libraries »
  (valeur vide) puis une option par bibliothèque, dans l'ordre de `GET /api/v1/libraries` ;
- cinq cartes, chacune une région nommée par son titre :
  `page.getByRole('region', { name: 'Copies' | 'On loan now' | 'Overdue' | 'Holds in queue' | 'Ready for pickup', exact: true })`.
  Dans chaque carte, le chiffre est l'élément `.counter-value` ; la carte « Copies » a
  en plus `.counter-subtitle` (« N on the shelf ») ;
- échec : `<p role="alert">Could not load the overview. Try again later.</p>` à la place
  des cartes ;
- élève : `<h1>Welcome to BookSnap</h1>` seul.

Les chiffres se rechargent à chaque changement du sélecteur : attendre la valeur avec
`await expect(locator).toHaveText(...)`, jamais lire juste après `selectOption`.

**Données de bout en bout.** La base `booksnap_e2e` est **partagée par tous les fichiers
de spec d'une exécution** (`workers: 1`, reconstruite une fois par exécution) : d'autres
specs y créent des emprunts, des copies et des bibliothèques. Aucun test ne peut donc
affirmer un chiffre absolu sur « All libraries », ni sur `Preschool` ou `Primary`. Les
scénarios qui nomment « Primary », « Preschool » ou « Annex » se jouent sur des
**bibliothèques créées par le test, au nom unique** (`uniqueTitle('Dashboard Primary')`
de `support/lifecycle-fixtures.js`) ; « All libraries » se teste par différence (lire la
valeur, créer, recharger, comparer).

L'état se prépare en SQL avec `queryE2eDb` (`support/e2e-db.js`) — à écrire dans le
fichier de spec ou dans un nouveau `web/test/e2e/support/dashboard-fixtures.js` :

- bibliothèque : `INSERT INTO library (name) VALUES (...) RETURNING id` (les règles de
  prêt ont des valeurs par défaut) ;
- copie : `INSERT INTO copy (book_id, section_name, identification_code, library_id, status) VALUES (...) RETURNING id`,
  `book_id` d'un livre des fixtures (ex. `SELECT id FROM book WHERE title = 'Sapiens'`) ;
  copie supprimée : `UPDATE copy SET deleted_at = now() WHERE id = ...` ;
- emprunt : `INSERT INTO borrowing (copy_id, user_id, status, start_date, end_date) VALUES (...)`.
  **Piège** : tout `INSERT` dans `borrowing`, quel que soit son statut, déclenche
  `trg_borrowing_insert` qui passe la copie à `borrowed`. Un test qui compte aussi les
  copies doit créer ses emprunts sur d'autres copies, ou fixer `copy.status` après coup.
  Index unique : un seul emprunt `borrowed`/`overdue` par copie (`uq_borrowing_one_active_per_copy`) ;
- réservation : `INSERT INTO hold (book_id, library_id, user_id, status, copy_id, start_date, end_date) VALUES (...)`.
  Index unique : une seule réservation `pending`/`active` par couple (élève, livre)
  (`uq_hold_one_active_per_user_book`) : varier l'élève ou le livre ;
- élèves : `INSERT INTO users (first_name, last_name, email) VALUES (...) RETURNING id`
  (rôle `user` par défaut), ou `clara()` de `support/lifecycle-fixtures.js`.

Comptes : `ACCOUNTS.librarian` (Bob), `ACCOUNTS.admin` (Alice), `ACCOUNTS.user` (Clara)
de `support/accounts.js`, connexion par `signIn(page, account)` de `support/sign-in.js`.

**Données d'intégration.** `@SpringBootTest` + `@AutoConfigureMockMvc` +
`@Transactional` (tout est annulé : `lifecycle_event` est en ajout seul), sur le modèle
de `server/src/test/java/net/booksnap/domain/library/api/LibraryTest.java` :
`.with(user("…").roles("USER" | "LIBRARIAN" | "ADMIN"))`, état posé par `JdbcTemplate`.

| Scénario | Niveau | Fichier de test | Pilote | Préparation |
|---|---|---|---|---|
| un bibliothécaire arrive sur le tableau de bord | end-to-end | `web/test/e2e/dashboard.spec.js` | `signIn(page, ACCOUNTS.librarian)` puis la page `/` : titre `h1`, `getByLabel('Library')` et sa valeur sélectionnée, les cinq régions, absence de « Welcome to BookSnap » | aucune |
| un administrateur voit le même tableau de bord | end-to-end | `web/test/e2e/dashboard.spec.js` | `signIn(page, ACCOUNTS.admin)`, `page.goto('/')` | aucune |
| un élève garde l'écran d'accueil actuel | end-to-end | `web/test/e2e/dashboard.spec.js` | `signIn(page, ACCOUNTS.user)`, `page.goto('/')` : « Welcome to BookSnap » visible ; ni `h1` « Library overview », ni `getByLabel('Library')`, ni aucune des cinq régions | aucune |
| les données du tableau de bord sont refusées à un élève | back integration | `server/src/test/java/net/booksnap/domain/dashboard/api/DashboardTest.java` | `GET /api/v1/dashboard/counters` avec `user(...).roles("USER")` → 403 | aucune |
| les données du tableau de bord sont refusées sans session | back integration | `server/src/test/java/net/booksnap/domain/dashboard/api/DashboardTest.java` | `GET /api/v1/dashboard/counters` sans utilisateur → 401 | aucune |
| « Copies » ne compte que les copies possédées, et « on the shelf » que celles empruntables | end-to-end | `web/test/e2e/dashboard.spec.js` | Bob sur `/`, `selectOption` de la bibliothèque créée ; région « Copies » : `.counter-value` et `.counter-subtitle` | bibliothèque créée ; 8 copies insérées avec les statuts du scénario, la 8e `available` puis `deleted_at = now()`. Aucun emprunt ni réservation inséré (statuts posés directement sur `copy`) |
| « On loan now » compte les emprunts en cours, à l'heure comme en retard | end-to-end | `web/test/e2e/dashboard.spec.js` | idem, région « On loan now » | bibliothèque créée ; une copie par emprunt `borrowed`/`overdue` ; les `returned`/`lost` peuvent partager une copie |
| « Overdue » ne compte que les emprunts en retard | end-to-end | `web/test/e2e/dashboard.spec.js` | idem, région « Overdue » | bibliothèque créée ; 2 emprunts `borrowed` dont un avec `end_date = current_date`, 1 `overdue` (`end_date` passée) |
| les cartes de réservations comptent les réservations en attente et prêtes à retirer | end-to-end | `web/test/e2e/dashboard.spec.js` | idem, régions « Holds in queue » et « Ready for pickup » | bibliothèque créée ; 6 réservations `library_id` = elle, statuts du scénario ; `active`/`expired`/`fulfilled` avec une `copy_id` de cette bibliothèque et des dates, `pending`/`cancelled` sans copie ; élèves distincts |
| le sélecteur propose toutes les bibliothèques après « All libraries » | end-to-end | `web/test/e2e/dashboard.spec.js` | Bob sur `/`, textes des `option` de `getByLabel('Library')` | aucune. D'autres bibliothèques peuvent exister : affirmer que la 1re option est « All libraries », que « Preschool » précède « Primary », et que les suivantes sont dans l'ordre de `GET /api/v1/libraries` |
| choisir une bibliothèque n'affiche que ses chiffres | end-to-end | `web/test/e2e/dashboard.spec.js` | Bob sur `/`, deux `selectOption` successifs, régions « On loan now » et « Holds in queue » | deux bibliothèques créées, à la place de Preschool et Primary : la 1re avec 1 emprunt `borrowed` et 1 réservation `pending`, la 2e avec 2 emprunts `borrowed` |
| « All libraries » additionne toutes les bibliothèques | end-to-end | `web/test/e2e/dashboard.spec.js` | Bob sur `/` sans toucher au sélecteur : lire « On loan now », insérer, `page.reload()`, relire | deux bibliothèques créées, 1 emprunt `borrowed` dans l'une, 2 dans l'autre ; attendu : valeur initiale + 3 |
| une bibliothèque sans activité affiche des zéros | end-to-end | `web/test/e2e/dashboard.spec.js` | Bob sur `/`, `selectOption` de la bibliothèque créée, les cinq `.counter-value` et le sous-titre | bibliothèque créée, rien d'autre |
| le choix de bibliothèque n'est pas mémorisé | end-to-end | `web/test/e2e/dashboard.spec.js` | Bob sur `/`, `selectOption('Primary')`, `page.reload()`, valeur affichée du sélecteur | aucune |
| les chiffres ne peuvent pas être chargés | end-to-end | `web/test/e2e/dashboard.spec.js` | `page.route('**/api/v1/dashboard/counters*', route => route.fulfill({ status: 500, body: '{}' }))` avant `signIn` ; `getByRole('alert')` et absence des cinq régions | aucune (modèle : `see-library.spec.js`, « the list cannot be loaded ») |

**Tests des critères, hors scénarios** (même fichier, même préparation ; nom libre,
sans préfixe `US-01:` puisqu'ils ne portent pas un scénario) :

- `DashboardTest` — `GET /api/v1/dashboard/counters?libraryId=999999999` en `LIBRARIAN` → 404 ;
- `DashboardTest` — sans `libraryId`, les compteurs couvrent toutes les bibliothèques :
  lire la réponse, insérer par `JdbcTemplate` une bibliothèque et un emprunt `borrowed`
  sur une copie de celle-ci, relire → `loansInProgress` a augmenté de 1 ;
- `server/src/test/java/net/booksnap/config/ApiAuthorizationMatrixTest.java` — ajouter à
  `permissionMatrix()`, dans un groupe `// DashboardController`,
  `Arguments.of(HttpMethod.GET, "/api/v1/dashboard/counters", STAFF)`, et corriger le
  nombre d'endpoints annoncé dans sa Javadoc (elle dit 48 ; la liste en compte déjà 49,
  ce sera 50).

### Tests existants que la story change

Aucun. Aucun test n'affirme « Welcome to BookSnap » ni le contenu de la page d'accueil.

### Non automatisés

Aucun.

---

## Étapes

### 1. Les comptages dans les repositories

Trois repositories existants, une requête JPQL par compteur. La bibliothèque est
facultative : `(:libraryId IS NULL OR … = :libraryId)`.

```java
// server/src/main/java/net/booksnap/domain/copy/repository/CopyRepository.java
@Query("SELECT count(c) FROM Copy c WHERE c.deletedAt IS NULL AND c.status IN :statuses "
     + "AND (:libraryId IS NULL OR c.library.id = :libraryId)")
long countLiveByStatusIn(@Param("statuses") Collection<Status> statuses, @Param("libraryId") Long libraryId);
```

- `BorrowingRepository.countByStatusIn(Collection<Status> statuses, Long libraryId)` :
  même forme, filtre `b.copy.library.id`. **Pas** de filtre `deleted_at` : un emprunt
  en cours sur une copie supprimée n'est pas possible (la suppression est refusée,
  `CopyHasActiveLoanOrHoldException`), et l'emprunt n'appartient qu'à la bibliothèque de
  sa copie.
- `HoldRepository.countByStatus(Status status, Long libraryId)` : filtre
  `h.library.id`, **jamais** `h.copy.library` (une réservation `pending` n'a pas de copie).

Nommer ces méthodes avec `@Query` explicite : un nom dérivé par Spring Data ne sait pas
exprimer « bibliothèque facultative ».

### 2. Les ensembles de statuts

Dans `server/src/main/java/net/booksnap/domain/copy/Status.java`, ajouter la liste des
statuts d'une copie **possédée** — `available`, `borrowed`, `on_hold`, `damaged` (ni
`lost`, ni `removed`, README de la feature) — sur le modèle de
`borrowing.Status.ACTIVE` : `public static final List<Status> OWNED = List.of(...)`.
« On the shelf » ne crée pas de seconde définition : la dériver de `isBorrowable()`
(`Arrays.stream(values()).filter(Status::isBorrowable).toList()`), constante `ON_THE_SHELF`
à côté. Ainsi le chiffre suit le comptoir si `isBorrowable()` change.

### 3. Le service et la réponse

Nouveau paquet `net.booksnap.domain.dashboard`, rangé comme les autres domaines :

- `api/dto/DashboardCountersResponse.java` — `record` aux six champs `long` de la carte
  des tests (`ownedCopies`, `copiesOnTheShelf`, `loansInProgress`, `overdueLoans`,
  `holdsInQueue`, `holdsReadyForPickup`). Les noms suivent le glossaire (« loan in
  progress », « overdue loan », « hold »).
- `service/DashboardService.java` + `service/DashboardServiceImpl.java` —
  `DashboardCountersResponse getCounters(Long libraryId)`, classe annotée
  `@Transactional(readOnly = true)` comme `LibraryServiceImpl`. Si `libraryId` n'est pas
  nul et que `libraryRepository.existsById(libraryId)` est faux :
  `throw new LibraryNotFoundException(libraryId)`. Puis les six comptages :
  `CopyRepository` avec `Status.OWNED` et `Status.ON_THE_SHELF` ;
  `BorrowingRepository` avec `borrowing.Status.ACTIVE` et `List.of(borrowing.Status.overdue)` ;
  `HoldRepository` avec `hold.Status.pending` et `hold.Status.active`.

Trois enums s'appellent `Status` : importer l'un, qualifier les deux autres.

Le retard se lit **uniquement** dans `borrowing.status` ; ne jamais comparer `end_date`
à aujourd'hui (spec, décision « Le retard est lu dans `borrowing.status` »).

### 4. Le contrôleur et la règle d'accès

- `server/src/main/java/net/booksnap/domain/dashboard/api/DashboardController.java`,
  `@RestController @Validated @RequestMapping("api/v1/dashboard")` comme `ArchiveController` :

  ```java
  @GetMapping("/counters")
  public DashboardCountersResponse getCounters(@RequestParam(required = false) Long libraryId)
  ```

- `server/src/main/java/net/booksnap/config/SecurityConfig.java`, méthode `authorize` :
  un groupe `// --- Dashboard ---` avec
  `.requestMatchers(HttpMethod.GET, "/api/v1/dashboard/counters").hasAnyRole(LIBRARIAN, ADMIN)`,
  avant le bloc « Everything else ». Pas de `/api/v1/dashboard/**` : la classe interdit
  toute règle plus large que les endpoints qu'elle couvre, et US-02/US-03 ajouteront
  chacune sa ligne.
- `docs/business-rules/REGLES-METIER-ACCES.md`, §3 : une ligne
  « Consulter les compteurs du tableau de bord | `GET /dashboard/counters` | ❌ | ✅ | ✅ ».
  `SecurityConfig` se présente comme l'implémentation de cette matrice.

### 5. La requête Bruno

`server/API/DashboardController/folder.bru` (`seq: 12`, `auth: inherit`, un bloc `docs`
sur le modèle de `ArchiveController/folder.bru` : méthode, chemin, rôles, sens de
`libraryId` absent et du 404) et `getCounters.bru` :
`url: {{vipa}}/api/v1/dashboard/counters`, `params:query { ~libraryId: 1 }` (désactivé
par défaut, comme `~sort` dans `BookController/getAllBooks.bru`).

### 6. L'appel d'API côté front

- `web/src/api/api-routes.js` : `DASHBOARD: '/api/v1/dashboard'` (ordre alphabétique).
- Nouveau `web/src/api/dashboard.js`, `getDashboardCounters(libraryId)` sur le modèle de
  `getLibraries` dans `web/src/api/library.js` : `apiFetch`, `?libraryId=` seulement si
  une bibliothèque est choisie, `throw` d'une `Error` avec `error.status` si
  `!response.ok`.

### 7. Les cartes

Nouveau composant `web/src/features/dashboard/counter-cards-bks/counter-cards-bks.js`
(+ `counter-cards-bks-styles.js`), propriété `.counters` (la réponse de l'étape 3),
sans appel réseau. Il rend cinq `<section aria-labelledby=…>` titrées par un `<h2>`
(« Copies », « On loan now », « Overdue », « Holds in queue », « Ready for pickup »),
le chiffre dans `<p class="counter-value">`, et sous « Copies »
`<p class="counter-subtitle">${copiesOnTheShelf} on the shelf</p>`. Le nombre est
affiché tel quel. Les `id` des titres sont uniques dans la racine du composant. Les
classes et les régions sont le contrat de la carte des tests : ne pas les renommer.

### 8. La page d'accueil

`web/src/views/home-view/home-view.js` :

- `isStaff()` faux → rendu actuel, inchangé.
- `isStaff()` vrai → `<h1>Library overview</h1>`, le `<label for="dashboard-library">Library</label>`
  + `<select id="dashboard-library">` (option « All libraries » de valeur `''`, puis les
  bibliothèques), puis `<counter-cards-bks>`.
- Deux `Task` (`@lit/task`) comme dans `archive-view.js` : les bibliothèques
  (`getLibraries`, sans argument) et les compteurs
  (`args: () => [this._libraryId]`, `getDashboardCounters`). `_libraryId` est un état
  initialisé à `''` dans le constructeur et nulle part ailleurs : c'est ce qui fait
  repartir chaque ouverture sur « All libraries ».
- En attente : `<spinner-bks>`. Si l'une des deux tâches échoue :
  `<p role="alert">Could not load the overview. Try again later.</p>` à la place des
  cartes (le sélecteur ne peut pas être construit sans la liste ; lecture de la spec
  retenue : « les données » couvrent les deux appels).

**Le piège de l'étape.** Les `Task` ne doivent **pas exister** pour un élève : créées
en champs de classe, elles partent au premier rendu, `GET /api/v1/libraries` et
`/dashboard/counters` répondent 403, et `apiFetch` (`web/src/api/http.js`,
`announceRefusal`) diffuse `ACCESS_DENIED_EVENT` — Clara verrait « You do not have
permission to do that » sur son écran d'accueil. Les construire dans le constructeur
sous `if (isStaff())`. Changer de session passe toujours par `/login`, si bien que
`home-view` est recréé : le rôle lu au constructeur est celui de la session en cours.

Styles dans `home-view-styles.js` : garder `sharedStyles` **en premier**. S'il passe en
dernier, un style propre au `select` doit utiliser un sélecteur plus spécifique
(`select#dashboard-library`), cf. `.claude/CLAUDE.md`.

### 9. Vérifier

`cd server && ./mvnw -q test` (base `docker compose up -d db`), `npm run lint` et
`npm run test:e2e` dans `web/`. Puis la vérification de bout en bout de la spec.

---

## Traçabilité des critères d'acceptation

| Critère de la spec | Étape |
|---|---|
| Chaque scénario a un test `US-01: …` | carte des tests (test-writer) ; 9 |
| La suite complète passe | 9 |
| `npm run lint` sans nouvelle erreur | 6, 7, 8, 9 |
| `.bru` du nouvel endpoint | 5 |
| Accès déclaré dans `SecurityConfig` et dans `ApiAuthorizationMatrixTest` | 4 ; carte des tests (ligne de la matrice) |
| Bibliothèque en paramètre optionnel, absente = toutes, inconnue = 404 | 1, 3, 4 ; tests des critères |
| Aucune migration, `ddl-auto=validate` | aucune étape ne touche au schéma ; 9 (démarrage) |
| Conventions front (vue, `api/*.js`, `-styles.js`) | 6, 7, 8 |
| Commentaires en anglais et limités | toutes ; le seul commentaire justifié est la création conditionnelle des `Task` (étape 8) |

L'étape 4 met aussi à jour la matrice de `REGLES-METIER-ACCES.md` : aucun critère ne le
demande, mais `SecurityConfig` est documenté comme l'implémentation de ce tableau ; c'est
de l'entretien, pas une extension du périmètre.

---

## Où ça risque de casser

- **Étape 1, `:libraryId IS NULL`.** Hibernate 6 lie un `Long` nul en `bigint` et
  PostgreSQL l'accepte ; si le démarrage ou le premier appel échoue sur « could not
  determine data type of parameter », remplacer par deux méthodes (avec et sans
  bibliothèque) plutôt que par un `CAST` dans la requête.
- **Étape 3, mauvais `Status`.** `copy.Status`, `borrowing.Status` et `hold.Status`
  coexistent ; un import automatique du mauvais compile parfois (`ACTIVE` existe dans
  `borrowing` et `hold`) et compte les réservations au lieu des emprunts.
- **Étape 8, toast chez l'élève.** Symptôme : le test « un élève garde l'écran
  d'accueil actuel » passe, mais un message « You do not have permission… » apparaît ;
  ou un test d'une autre spec qui se connecte comme élève voit ce message. Cause : une
  requête du personnel partie pour un élève.
- **Tests de bout en bout instables.** Un test qui lit un chiffre juste après
  `selectOption` lit l'ancien ; un test qui affirme un absolu sur « All libraries »,
  Preschool ou Primary passe seul et échoue dans la suite complète.
- **Tests d'intégration qui insèrent des emprunts** : `trg_borrowing_insert` change le
  statut de la copie ; une copie comptée « on the shelf » peut disparaître du chiffre.

---

## Problèmes trouvés dans la spec

Aucun bloquant. Un point lu plutôt que tranché : la spec dit « si les données ne
peuvent pas être chargées » sans distinguer la liste des bibliothèques des chiffres.
Le plan applique le même message aux deux échecs (étape 8) ; seul l'échec des chiffres
a un scénario.
