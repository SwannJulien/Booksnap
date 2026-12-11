# US-02 — Plan d'implémentation

[← Spec](US-02-annuler-les-reservations-sans-copie-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin dans le code
> tel qu'il était le 2026-11-11 et peut être supprimé une fois la story livrée.

## État des lieux

US-01 est livrée (commits `40334b4`, `b29a706`) :

- `BorrowingServiceImpl.markBorrowingLost` verrouille l'emprunt
  (`findByIdForUpdate`), refuse un emprunt clos (`BorrowingClosedException` → 409),
  passe l'emprunt à `lost` par `saveAndFlush`, puis `entityManager.refresh(copy)`.
  Le trigger `fn_sync_copy_on_borrowing_update` (`V14`) passe la copie à `lost`,
  `fn_log_borrowing_event` (`V14`) écrit l'événement `lost`. **Aucune réservation
  n'est touchée.**
- `mark-lost-modal-bks` (`web/src/features/borrowing/mark-lost-modal-bks/`) affiche
  un seul paragraphe `.mark-lost-hint` et ne fait aucun appel avant la confirmation.
  `borrowing-view` lui passe `borrowingId`, `bookTitle`, `identificationCode`,
  `studentName` ; **la bibliothèque de l'emprunt n'est connue ni de la vue ni de la
  modale** (`BorrowingResponse` ne la porte pas).

Côté réservations :

- `hold_status` (`V1`) : `pending`, `active`, `expired`, `fulfilled`. Java :
  `net.booksnap.domain.hold.Status`, `ACTIVE = List.of(pending, active)`.
- `fn_sync_copy_on_hold_update` (`V1`) n'a aucune branche pour `pending → cancelled`
  et n'en a pas besoin : une réservation `pending` n'a pas de copie.
- `fn_log_hold_event` (`V10`, jamais redéfinie depuis) mappe `active`, `expired`,
  `fulfilled` ; tout autre état → `event IS NULL` → aucune trace.
- `HoldServiceImpl.getHolds` sans `status` liste `List.of(pending, active)` : une
  réservation `cancelled` en est exclue sans rien changer. Avec `?status=cancelled`,
  la conversion en `Status` échoue aujourd'hui (valeur inconnue).
- `HoldController.getHolds` prend déjà `@RequestParam Status status` : ajouter la
  valeur à l'enum suffit pour le filtre.
- L'index `uq_hold_one_active_per_user_book` ne couvre que `pending`/`active` : un
  élève dont la réservation est `cancelled` peut réserver à nouveau, sans rien
  changer.
- `borrowing-view.js` : `QUICK_FILTERS[HOLD]` n'a pas « Cancelled » ;
  `_holdStatusTpl` tombe sur « Waiting » pour tout état inconnu.
- `lifecycleEventFormatter.js` : pas de `hold_cancelled` (retomberait sur le type
  brut).
- `LifecycleEventType` (Java) : sans `hold_cancelled`, **la lecture de l'historique
  d'un livre qui contient un tel événement plante** (`@Enumerated(STRING)` sur
  `LifecycleEvent.type`) — pas seulement un libellé manquant.

Côté création d'une réservation (amendement de la spec) :

- `HoldServiceImpl.createHold` charge la copie par `findByIdAndDeletedAtIsNull`
  (une copie `lost` passe), refuse une copie `available` dans la bibliothèque
  (`BookHasAvailableCopyException`), puis un doublon (`HoldAlreadyExistsException`).
- Les refus sont des `HoldRefusedError` (`server/src/main/java/net/booksnap/exception/HoldRefusedError.java`)
  portant un `HoldRefusalReason` (`copy_available`, `duplicate_hold`), un handler
  par exception dans `GlobalExceptionHandler`.
- `hold-modal-bks._handleConfirmYes` traduit chaque `err.reason` en texte, avec
  `this.libraryName` ; sinon `err.message`.
- `copy-table-bks._getDropdownOptions` : « Hold a book » ssi
  `!libraryHasAvailableCopy`. Pour le personnel, `this.copies` contient les copies
  `lost` (`BookServiceImpl`, `findVisibleByBookId(…, visibility.includesLost(), …)`)
  et jamais les supprimées.

---

## Choix de conception

- **Le contrat de l'aperçu : `GET /api/v1/borrowings/{borrowingId}/lost-preview`**,
  qui renvoie `200` et
  `{ "libraryName": "Preschool", "holdsToCancel": [ { "holdId", "userId", "firstName", "lastName" } ] }`,
  `holdsToCancel` dans l'ordre de la file (`created_date`), vide quand une copie
  reste à la bibliothèque. Pour un emprunt **déjà clos**, il renvoie `200` avec une
  liste vide, pas `409` ; `404` pour un emprunt inconnu. Le calcul est celui de la
  confirmation (même méthode de `HoldServiceImpl`), à ceci près qu'il ne modifie
  rien.
  Rejeté : (a) laisser le front composer `GET /holds` filtré par livre et
  bibliothèque avec le décompte des copies — la règle « plus aucune copie non
  perdue » serait écrite deux fois, et le front ne connaît pas la bibliothèque de
  l'emprunt ; (b) un `POST …/lost?dryRun=true` — aucun endpoint du projet ne fait
  ça, et un `POST` de lecture brouille la matrice d'autorisations ; (c) un `409`
  pour un emprunt clos — le test US-01 « the loan was closed in the meantime » rend
  l'emprunt **après** l'ouverture de la modale, alors que l'aperçu est peut-être
  encore en vol : un `409` ferait basculer la modale sur « is not out on loan »
  avant le clic, et le test deviendrait aléatoire. Le `409` reste celui du `POST`.
  Revenir dessus coûte : un endpoint, un `.bru`, une ligne de la matrice, un appel
  front. Stories suivantes : aucune dans FEAT10 ; l'annulation par l'élève (hors
  périmètre) n'en aura pas besoin.

---

## Carte des tests

À l'usage d'un rédacteur de tests qui ne lit que cette section et la spec. Titres
des tests en anglais, préfixés `US-02:`.

**Contrat créé par cette story** (les tests sont écrits avant le code et échouent
jusqu'à ce qu'il existe) :

- `GET /api/v1/borrowings/{borrowingId}/lost-preview` (`LIBRARIAN`, `ADMIN`) →
  `200 { "libraryName": string, "holdsToCancel": [ { "holdId": number, "userId": number, "firstName": string, "lastName": string } ] }`,
  ordre de la file ; liste vide si une copie non perdue du livre reste à la
  bibliothèque de l'emprunt, ou si l'emprunt est déjà clos ; `404` si inconnu.
- `POST /api/v1/borrowings/{borrowingId}/lost` (existant, US-01) annule en plus les
  réservations `pending` concernées. Sa réponse ne change pas.
- `GET /api/v1/holds?status=cancelled` liste les réservations annulées
  (`HoldResponse`, `status: "cancelled"`) ; sans `status`, elles sont exclues.
- Journal : un événement `hold_cancelled` par réservation annulée, `book_id` du
  livre, `copy_id` nul, `student.firstName/lastName` figés ; dans l'historique du
  livre (`GET /api/v1/books/{bookId}/history`), il vient après l'événement `lost`.
- `POST /api/v1/holds` `{ copyId, userId }` (existant) : quand la bibliothèque de
  la copie n'a plus aucune copie non supprimée et non `lost` du livre (la copie
  de départ comprise), `409`
  `{ "status": 409, "message": "No copy of this book is left at {library}: it cannot be held there.", "reason": "no_copy_left", … }`,
  et aucune ligne `hold` n'est écrite.
- Interface : la modale « Mark as lost? » affiche un second paragraphe sous
  `.mark-lost-hint` quand `holdsToCancel` n'est pas vide, sinon rien ; l'onglet
  « On Hold » de `/borrowings` a un filtre « Cancelled » et la pastille
  « Cancelled ». Historique : « Hold cancelled: {First} {Last} ».

| Scénario | Niveau | Fichier | Pilote | Mise en place |
|---|---|---|---|---|
| la modale annonce l'annulation d'une réservation | end-to-end | `web/test/e2e/borrowing-view.spec.js` | `/borrowings`, recherche par l'élève emprunteur, ligne → « More actions » → menuitem « Mark as lost » ; texte exact du paragraphe sous la description | `signIn(ACCOUNTS.librarian)` ; `createBook(page, …)` (une copie à Preschool, `libraryId: 1`) ; `createStudent()` du fichier ×2 ; `borrowFor` ; réservation `pending` du second élève par `POST /api/v1/holds` `{ copyId, userId }` (copie empruntée), ou SQL comme `insertPendingHold` de `holds.spec.js`. Attendre la réponse de `…/lost-preview` avant d'asserter. |
| la modale nomme toutes les réservations annulées, dans l'ordre de la file | end-to-end | `web/test/e2e/borrowing-view.spec.js` | idem | trois réservations posées l'une après l'autre (des `created_date` distincts : par l'API en séquence, ou SQL avec `now() - interval '3 hours'`, `'2 hours'`, `'1 hour'`) ; texte attendu « …the holds of A, B and C will be cancelled. » |
| confirmer annule les réservations | end-to-end | `web/test/e2e/borrowing-view.spec.js` | modale → bouton `{ name: 'Mark as lost', exact: true }` ; puis onglet « On Hold », recherche par le nom de l'élève qui réservait, filtres « Cancelled », « All Holds », « Waiting » (`{ exact: true }`) ; pastille « Cancelled » dans la ligne | comme le premier scénario |
| l'historique du livre dit que la réservation a été annulée | end-to-end | `web/test/e2e/borrowing-view.spec.js` | `openBookHistoryFromCatalog(page, title)` (`support/lifecycle-fixtures.js`) ; ordre « Lost while borrowed by … » puis « Hold cancelled: … » ; absence de « Hold expired: … » | réservation posée, puis perte par `markLost(page, borrowing.id)` (fixture, API) |
| une autre copie reste à la bibliothèque, rien n'est annulé (3 exemples) | intégration | `server/src/test/java/net/booksnap/domain/borrowing/api/LostLoanTest.java` | `GET /api/v1/borrowings/{id}/lost-preview` → `holdsToCancel` vide ; `POST …/lost` ; ligne `hold` toujours `pending` | helpers du fichier : `createBook`, `addCopy` (Preschool), `borrow`, `markLost`, `insertPendingHold`, `holdRow`, `afterWrite`. Seconde copie : empruntée par un autre élève ; `UPDATE copy SET status = 'damaged'` (flush avant, clear après, comme `damagedCopyThatWasBorrowedBecomesLost`) ; `on_hold` : `INSERT INTO hold (…, copy_id, status) VALUES (…, 'active')` — le trigger `fn_sync_copy_on_hold_insert` met la copie `on_hold` — ou emprunt + réservation + retour (promotion). Un test paramétré ou trois tests, chacun nommé d'après son exemple. |
| une copie dans une autre bibliothèque n'empêche pas l'annulation | intégration | `LostLoanTest.java` | `POST …/lost` ; ligne `hold` `cancelled` | copie disponible ajoutée à Primary (`addCopy` à étendre d'un `libraryId` ; id de Primary par `SELECT id FROM library WHERE name = 'Primary'`) |
| les réservations des autres bibliothèques ne sont pas touchées | intégration | `LostLoanTest.java` | `GET …/lost-preview` vide ; `POST …/lost` ; réservation Primary toujours `pending` | copie à Primary empruntée ; réservation `pending` à Primary (`insertPendingHold` à étendre d'un `libraryId`) |
| la réservation active d'une autre copie n'est pas touchée | intégration | `LostLoanTest.java` | `POST …/lost` ; réservation active : `status` `active`, `copy_id` inchangé | comme l'exemple `on_hold` ci-dessus |
| sans réservation, la modale n'annonce rien | end-to-end | `web/test/e2e/borrowing-view.spec.js` | modale ouverte ; **attendre la réponse de `…/lost-preview`** puis vérifier qu'aucun texte « will be cancelled » n'est affiché et que la description US-01 l'est | `createLoan(page)` du fichier |
| abandonner ne touche pas aux réservations | end-to-end | `web/test/e2e/borrowing-view.spec.js` | modale (annonce visible) → `{ name: 'Cancel', exact: true }` ; réservation toujours `pending` (`queryE2eDb`) ou toujours « Waiting » dans « On Hold » | comme le premier scénario |
| une réservation posée pendant la confirmation est annulée aussi | intégration | `LostLoanTest.java` | `GET …/lost-preview` → vide ; puis réservation créée ; puis `POST …/lost` ; ligne `hold` `cancelled` | réservation par `POST /api/v1/holds` (copie empruntée) ou `insertPendingHold`, `afterWrite()` entre les requêtes |
| une copie retrouvée ne rétablit pas les réservations annulées | intégration | `LostLoanTest.java` | `PUT /api/v1/copies/{copyId}` `{"status":"available"}` (comme `lostCopyThatIsFoundGoesBackOnTheShelfAndTheLoanStaysLost`) ; copie `available`, réservation `cancelled` | réservation, perte |
| l'élève dont la réservation a été annulée peut réserver à nouveau | intégration | `LostLoanTest.java` | `POST /api/v1/holds` `{ copyId: <copie Primary>, userId }` → `201`, `status` `pending` ; bibliothèque de la ligne `hold` = Primary | réservation Preschool annulée par la perte ; copie à Primary empruntée par un autre élève |
| le menu n'offre plus de réserver là où il ne reste aucune copie | end-to-end | `web/test/e2e/holds.spec.js` | `/catalog`, `openCatalogCopies(page, book)` puis `openCopyMenu(page, copy)` du fichier ; `holdMenuItem(page)` absent — attendre d'abord un autre item du menu (« Print QR Code ») pour que l'absence prouve quelque chose | `createBook(page, …)` (une copie à Preschool) ; `borrow(page, copyId)` ; `markLost(page, borrowing.id)` (`support/lifecycle-fixtures.js`) |
| une copie perdue offre encore de réserver là où une autre copie reste | end-to-end | `web/test/e2e/holds.spec.js` | idem, sur la ligne de la copie perdue ; `holdMenuItem(page)` visible | `createBook` + `addCopy(page, bookId)` (Preschool) ; `borrow` des deux copies ; `markLost` de la première |
| l'API refuse une réservation là où il ne reste aucune copie | intégration | `server/src/test/java/net/booksnap/domain/hold/api/HoldTest.java` | `placeHold(userId, copyId, 409)` du fichier → `message` exact, `reason` = `no_copy_left` ; `holdCount(bookId)` inchangé | `createBook()`, `borrowAll(p1)`, puis `POST /api/v1/borrowings/{id}/lost` (en `admin`), `createStudent(…)` ; flush/clear entre requêtes si une lecture JPA suit une écriture SQL (voir l'en-tête de `LostLoanTest`) |
| la modale de réservation signale que la dernière copie a été perdue entre-temps | end-to-end | `web/test/e2e/holds.spec.js` | sur le modèle de « US-02: the modal flags a copy that became available » : `openHoldModal(page, book, copy)`, puis `markLost(page, borrowing.id)`, `chooseStudent`, `confirmHold` (renvoie la réponse : `409`) ; `p.error` a le texte exact ; aucune ligne `hold` de l'élève (`holdLibrary(student)` vide, ou `queryE2eDb`) | `createBook` (une copie à Preschool), `borrow`, `createStudent('…')` du fichier |
| l'API refuse de marquer la perte, aucune réservation n'est annulée | intégration | `LostLoanTest.java` | `POST …/return` puis `POST …/lost` → `409` ; ligne `hold` pas `cancelled` | comme `apiRefusesAReturnedLoanMarkedAsLost` ; noter qu'après le retour, la réservation est promue sur la copie rendue (`active`) : asserter « pas `cancelled` », comme la spec |

Pièges pour le rédacteur :

- **`LostLoanTest` est `@Transactional`** : toutes les requêtes partagent une
  transaction, donc `now()` et `CURRENT_TIMESTAMP` ne bougent pas. Des réservations
  insérées par SQL sans `created_date` explicite ont toutes le même : l'ordre de la
  file devient indéterminé. Les événements du journal partagent aussi
  `occurred_at` ; l'historique les ordonne alors par `id`.
- `holds.spec.js` et `HoldTest.java` contiennent déjà des tests `US-02:` d'une
  autre feature (réservations par bibliothèque). Les nouveaux s'y ajoutent sans
  toucher aux anciens ; leur titre doit rester distinct de ceux qui existent.
- `?status=cancelled` sur `GET /api/v1/holds` est la façon la plus directe de
  vérifier une annulation par l'API, en plus de `holdRow`.
- e2e : `{ exact: true }` sur « Cancel », « Close », et sur les filtres (« All
  Holds » / « Cancelled » …) — `modal-bks` a un « × » `aria-label="Close modal"`
  (`NOTES.md`). L'onglet des réservations est « On Hold » sur `/borrowings` ; sa
  recherche porte sur l'élève, jamais sur le titre.
- e2e : une absence (« n'annonce rien ») ne prouve rien tant que l'aperçu n'est pas
  revenu : `page.waitForResponse(r => r.url().includes('/lost-preview'))`, armé
  avant le clic sur le menuitem.

### Tests existants que cette story change

Aucun. `LostLoanTest` « US-01: the queue is not served » et « US-01: the
reservation is served by the other copy when it comes back » ont une seconde copie
empruntée à Preschool : rien n'y est annulé, ils restent vrais. Les tests e2e US-01
de la modale vérifient le texte exact du premier paragraphe, qui ne change pas.
Aucun test de `HoldTest.java` ni de `holds.spec.js` ne réserve dans une
bibliothèque dont toutes les copies sont perdues : le nouveau refus et la nouvelle
condition du menu ne les touchent pas.

### Non automatisé

Aucun.

---

## Étapes

### 1. Migrations : les valeurs d'énumération, puis le trigger

`server/src/main/resources/db/migration/V15__hold_cancelled_enum_values.sql` :

```sql
ALTER TYPE hold_status ADD VALUE 'cancelled';
ALTER TYPE lifecycle_event_type ADD VALUE 'hold_cancelled' AFTER 'hold_fulfilled';
```

Seules dans leur fichier, avec le commentaire d'en-tête de `V13` : une valeur
ajoutée ne peut servir dans la transaction qui l'ajoute, et Flyway exécute chaque
migration dans la sienne.

`V16__hold_cancelled_event.sql` : `CREATE OR REPLACE FUNCTION fn_log_hold_event()`,
copie **intégrale** du corps de `V10` (lignes 324-366) avec une branche de plus
dans le `CASE` :

```sql
WHEN 'cancelled' THEN 'hold_cancelled'::lifecycle_event_type
```

Le reste suffit tel quel : `copy_id` nul → `c` reste vide, `detail` ne garde que
`title` (`jsonb_strip_nulls`), l'élève est figé depuis `users`. Le trigger
`trg_hold_write_event` existe déjà ; ne pas le recréer. Pas de changement à
`fn_sync_copy_on_hold_update`.

Ne pas toucher au `CASE … ELSE 'hold_fulfilled'` du rattrapage de `V10`
(lignes 160-165) : c'est une migration appliquée, et le rattrapage n'a tourné
qu'une fois.

Le backend démarre sans l'étape 2 : `ddl-auto=validate` ne compare pas les valeurs
d'un enum PostgreSQL à l'enum Java. C'est la lecture d'un `cancelled` ou d'un
`hold_cancelled` qui planterait.

### 2. Énumérations Java

- `net.booksnap.domain.hold.Status` : `cancelled` après `fulfilled`. `ACTIVE`
  inchangé.
- `net.booksnap.domain.lifecycle.LifecycleEventType` : `hold_cancelled` après
  `hold_fulfilled`, et dans `BUSINESS` (c'est un événement métier ; sans copie, il
  ne masque jamais de `copy_status_changed` — `NOT_A_TWIN` compare `copyId`).

### 3. Requêtes : copies restantes et file d'une bibliothèque

`CopyRepository` :

```java
long countByBookIdAndLibraryIdAndIdNotAndStatusNotAndDeletedAtIsNull(
        Long bookId, Long libraryId, Long copyId, Status status);
```

`HoldRepository` :

```java
@EntityGraph(attributePaths = {"user"})
List<Hold> findByBookIdAndLibraryIdAndStatusOrderByCreatedDateAsc(Long bookId, Long libraryId, Status status);
```

Exclure la copie perdue **par son id** rend le décompte juste avant comme après le
flush de la perte : l'aperçu (copie encore `borrowed`) et la confirmation (copie
déjà `lost`) appellent la même méthode. C'est ce qui désamorce le premier point de
vigilance de la spec, plutôt qu'une dépendance à l'ordre de flush.

### 4. `HoldService` : calculer et annuler

`HoldService` / `HoldServiceImpl` :

```java
List<Hold> findHoldsLeftWithoutCopy(Copy lostCopy);   // @Transactional(readOnly = true)
List<Long> cancelHoldsLeftWithoutCopy(Copy lostCopy); // @Transactional(propagation = MANDATORY)
```

La définition de « copie restante » tient dans **une seule** méthode privée, que
l'étape 6 réutilise pour le refus :

```java
// true if the copy's library holds another non-deleted, non-lost copy of its book
private boolean hasCopyLeftBesides(Copy copy)
```

(le décompte de l'étape 3, statut `lost`, `> 0`). Les deux méthodes publiques :
si `hasCopyLeftBesides(lostCopy)`, liste vide ; sinon les `pending` du livre à la
bibliothèque de la copie, dans l'ordre de la file. `cancelHoldsLeftWithoutCopy` passe chacune à `cancelled`,
`saveAllAndFlush`, logue comme `promoteNextPendingHold`, renvoie les ids.

`MANDATORY`, comme `promoteNextPendingHold` : l'annulation n'a de sens que dans la
transaction de la perte (critère « même transaction »).

### 5. Annuler dans `markBorrowingLost`

`BorrowingServiceImpl.markBorrowingLost`, après `entityManager.refresh(copy)` :
`holdService.cancelHoldsLeftWithoutCopy(copy);`. Mettre à jour la Javadoc de la
méthode (« no hold is promoted » reste vrai ; ajouter que la file est annulée quand
plus aucune copie ne peut la servir).

**L'ordre compte pour l'historique** : `saveAndFlush(borrowing)` doit précéder
l'annulation. Dans une même transaction tous les événements ont le même
`occurred_at` (`now()`), et `findBookTimeline` trie par `occurredAt, id` : c'est
l'ordre d'insertion des triggers, donc l'ordre des flushes, qui met « Lost while
borrowed by » avant « Hold cancelled ». Le code actuel flushe déjà l'emprunt en
premier ; ne pas le déplacer.

Le refus `409` arrive avant toute écriture : rien à faire pour le scénario « l'API
refuse ».

### 6. Refuser une réservation là où il ne reste aucune copie

- `HoldRefusalReason` : `no_copy_left`.
- `server/src/main/java/net/booksnap/exception/hold/NoCopyLeftException.java`, sur
  le modèle de `BookHasAvailableCopyException(String libraryName)` :
  « No copy of this book is left at {libraryName}: it cannot be held there. »
- `GlobalExceptionHandler` : un handler `HoldRefusedError` / `409` /
  `HoldRefusalReason.no_copy_left`, copie de `handleBookHasAvailableCopy`.
- `HoldServiceImpl.createHold`, juste après le contrôle de copie `available` et
  avant celui du doublon :

  ```java
  if (copy.getStatus() == net.booksnap.domain.copy.Status.lost && !hasCopyLeftBesides(copy)) {
      throw new NoCopyLeftException(library.getName());
  }
  ```

  C'est la règle de la spec exprimée avec la méthode de l'étape 4 : « aucune copie
  restante, la copie de départ comprise » équivaut à « la copie de départ est
  perdue et aucune autre ne reste ». Une seule définition pour le refus et
  l'annulation (point de vigilance de la spec), une seule requête.
  `copy.getStatus()` est fiable ici : la copie vient d'être lue dans cette
  transaction, et une perte confirmée depuis un autre poste avant ce `POST` est
  déjà commitée (scénario de la modale de réservation).
- Avant le doublon : un élève qui a déjà une réservation et qui réserve depuis une
  bibliothèque sans copie reçoit `no_copy_left`. La spec ne tranche pas cet
  ordre ; celui-ci suit l'ordre existant (l'état du livre avant celui de l'élève).

### 7. L'endpoint d'aperçu

- `server/src/main/java/net/booksnap/domain/borrowing/api/dto/LostPreviewResponse.java` :

  ```java
  public record LostPreviewResponse(String libraryName, List<HoldToCancel> holdsToCancel) {
      public record HoldToCancel(Long holdId, Long userId, String firstName, String lastName) {}
  }
  ```

- `BorrowingService.previewBorrowingLost(Long borrowingId)` ;
  `BorrowingServiceImpl` en `@Transactional(readOnly = true)` :
  `borrowingRepository.findById` (pas de verrou) → `BorrowingNotFoundException` ;
  emprunt hors `Status.ACTIVE` → `holdsToCancel` vide ; sinon
  `holdService.findHoldsLeftWithoutCopy(borrowing.getCopy())`. `libraryName` depuis
  `copy.getLibrary().getName()`.
- `BorrowingController` : `@GetMapping("/{borrowingId}/lost-preview")`.
- `SecurityConfig.authorize` :
  `.requestMatchers(HttpMethod.GET, "/api/v1/borrowings/*/lost-preview").hasAnyRole(LIBRARIAN, ADMIN)`,
  à côté des autres règles `/borrowings`. **Oubli silencieux** : la règle de repli
  est `.anyRequest().authenticated()` (`NOTES.md`) — l'endpoint serait ouvert aux
  élèves. `GET /api/v1/borrowings/*` ne le couvre pas (un seul segment).
- `ApiAuthorizationMatrixTest` : une ligne
  `Arguments.of(HttpMethod.GET, "/api/v1/borrowings/" + ABSENT_ID + "/lost-preview", STAFF)`.
- `server/API/BorrowingController/lostPreview.bru`, `seq: 6`, sur le modèle de
  `markBorrowingLost.bru` (en `get`, sans en-tête CSRF).

### 8. Front : API et modale « Mark as lost? »

- `web/src/api/borrowing.js` : `getLostPreview(borrowingId)` →
  `{ libraryName, holdsToCancel }`, `Error` en cas d'échec. Mettre à jour le
  commentaire de `markBorrowingLost` (« the hold queue is not served » devient
  incomplet).
- `mark-lost-modal-bks.js` :
  - état `_holdsToCancel` (`[]`) et `_libraryName`, remis à zéro dans
    `_resetState` ;
  - dans `willUpdate`, quand `open` passe à vrai, lancer `getLostPreview` ; à la
    réponse, ignorer le résultat si `borrowingId` a changé ou si la modale s'est
    fermée entre-temps ; en cas d'erreur, `console.error` et rien d'affiché — la
    confirmation reste possible (le serveur annule de toute façon à la
    confirmation) ;
  - dans `_confirmTpl`, sous `.mark-lost-hint`, un second paragraphe quand
    `_holdsToCancel.length` : textes exacts du critère « Textes de l'interface ».
    Un helper statique pour la liste « A, B and C » (virgules, « and » avant le
    dernier) et le singulier/pluriel « the hold of » / « the holds of ».
  - Le bouton « Mark as lost » n'attend pas l'aperçu.
- `mark-lost-modal-bks-styles.js` : marge entre les deux paragraphes si besoin.

### 9. Front : onglet des réservations et historique

- `borrowing-view.js` : `{ label: 'Cancelled', status: 'cancelled' }` en fin de
  `QUICK_FILTERS[HOLD]` ; `case 'cancelled'` dans `_holdStatusTpl` →
  `<span class="status-pill status-cancelled">Cancelled</span>`. `_holdOptions`
  n'offre déjà rien hors `active`.
- `borrowing-view-styles.js` : `.status-cancelled`, neutre, distinct de
  `.status-waiting` (une annulation n'attend plus rien).
- `web/src/api/hold.js` : ajouter `'cancelled'` à la liste du commentaire de
  `getHolds`.
- `web/src/utils/lifecycleEventFormatter.js` :
  `hold_cancelled: event => \`Hold cancelled: ${studentName(event)}\``.
- `npm run lint` dans `web/`.

### 10. Front : menu du catalogue et modale de réservation

- `copy-table-bks._getDropdownOptions` : à côté de `libraryHasAvailableCopy`, un
  `libraryHasCopyLeft` — une copie de `this.copies` de la même bibliothèque dont
  le statut (en minuscules, comme le code voisin) n'est pas `lost`. « Hold a
  book » s'affiche ssi `!libraryHasAvailableCopy && libraryHasCopyLeft`. La copie
  de la ligne compte elle-même : sur une copie perdue où une autre reste, l'entrée
  reste (décision de la spec). Les copies supprimées ne sont jamais dans la liste.
- `hold-modal-bks._handleConfirmYes` : une branche `err.reason === 'no_copy_left'`
  sur le modèle de `copy_available`, texte construit avec `this.libraryName`,
  exactement celui du critère « Texte du refus ».

### 11. Documentation

- `docs/business-rules/REGLES-METIER-EMPRUNTS-RESERVATIONS.md` :
  - §3 « Perte d'un emprunt » : le paragraphe « Les réservations `pending` restent
    `pending` et sont servies par la prochaine copie… » devient faux quand c'était
    la dernière copie non perdue ; ajouter l'annulation (et le point 3 de la
    transaction : l'événement `hold_cancelled`) ;
  - §4 : énumération, tableau des statuts (`cancelled`, copie : aucune), cycle de
    vie (`pending --> cancelled`), §4 « Statut de la copie selon l'état de la
    réservation » (`cancelled` : inchangé) ;
  - §5, tableau des triggers : `pending → cancelled` ne touche pas la copie ;
  - §4 « Règles de création d'une réservation » : le refus `no_copy_left`, à côté
    de celui d'une copie disponible ; §6 C si l'exemple s'y prête.
- `.claude/CLAUDE.md`, tableau « Hold lifecycle » :
  `| \`cancelled\` | none | withdrawn while pending, e.g. no copy of the book left at its library |`.

### 12. Vérifier

`docker compose up -d db`, `cd server && ./mvnw -q test`, puis `npm run test:e2e`
et `npm run lint` dans `web/`. Le premier démarrage applique `V15`/`V16` à la base
de développement.

---

## Traçabilité des critères

| Critère de la spec | Étape |
|---|---|
| `hold_status` gagne `cancelled` ; `Status` Java ; `ACTIVE` inchangé | 1, 2 |
| Événement `hold_cancelled` écrit par le trigger, élève figé | 1, 2, 9 (libellé) |
| La modale obtient du backend les élèves concernés, contrat documenté dans un `.bru` | 3, 4, 7, 8 |
| Annulation dans la même transaction que la perte | 4 (`MANDATORY`), 5 |
| `GET /holds?status=cancelled` ; exclues sans `status` | 2 (rien d'autre : `getHolds` exclut déjà) |
| Textes de l'interface | 8 (modale), 9 (pastille, filtre, historique) |
| Refus en 409 `HoldRefusedError`, `reason` distinct | 4 (définition partagée), 6 |
| Texte du refus | 6 (API), 10 (modale de réservation) |
| Règles métier §4 et tableau « Hold lifecycle » | 11 |
| Critères permanents : tests nommés | carte des tests |
| Suite, e2e, lint | 12 |
| `.bru` d'un nouvel endpoint | 7 (`createHold.bru` inchangé : la requête ne change pas) |
| Nouvelle migration, aucune modifiée | 1 |
| `ddl-auto=validate` | 1, 2 (aucune colonne ne change) |
| Commentaires en anglais | toutes |

Pas d'étape sans critère : la ligne de `ApiAuthorizationMatrixTest` et la règle de
`SecurityConfig` servent le critère « contrat de l'aperçu » (un endpoint ouvert aux
élèves nommerait des élèves à n'importe quel compte connecté).

---

## Où ça risque de casser

- **Étape 1, `V16`** : `CREATE OR REPLACE` d'une fonction recopiée à la main. Une
  ligne oubliée du corps de `V10` ne fait pas échouer la migration ; elle fait
  disparaître des champs du journal. Comparer avec `V10` ligne à ligne.
- **Étape 2 oubliée** : `LifecycleHistoryTest` ou toute lecture d'historique
  contenant `hold_cancelled` répond 500 (`No enum constant
  …LifecycleEventType.hold_cancelled`), pas un libellé manquant.
- **Étape 5** : si l'annulation passe avant le flush de l'emprunt, l'historique
  affiche « Hold cancelled » avant « Lost while borrowed by » — même `occurred_at`,
  ordre par `id`.
- **Étape 6** : placer le contrôle `no_copy_left` *avant* celui de la copie
  `available` ne change rien (une bibliothèque sans copie restante n'a pas de
  copie disponible), mais le placer *après* le doublon fait répondre
  `duplicate_hold` au test de l'API si l'élève de la fixture a déjà réservé.
- **Étape 7** : sans la règle de `SecurityConfig`, tout passe sauf
  `ApiAuthorizationMatrixTest` (un élève reçoit 404 au lieu de 403).
- **Étape 8** : la réponse de l'aperçu d'une modale précédente qui arrive après la
  réouverture sur un autre emprunt annoncerait les mauvais élèves — d'où la garde
  sur `borrowingId`.
- **Étape 10** : la condition de l'entrée « Hold a book » s'ajoute à
  `!libraryHasAvailableCopy`, elle ne la remplace pas ; la remplacer réafficherait
  l'entrée là où une copie est disponible (test existant « US-02: the menu does not
  offer to hold when a copy of the library is available » de `holds.spec.js`).
- **Concurrence non couverte** : une réservation dont la transaction lit la copie
  encore `borrowed` puis committe *après* la lecture de la file par
  `cancelHoldsLeftWithoutCopy` reste `pending` — ni annulée, ni refusée.
  `createHold` ne verrouille rien. La spec ne le demande pas (« posée pendant la
  confirmation » veut dire avant le clic) ; fenêtre de quelques millisecondes.

---

## Problèmes trouvés dans la spec

- Mineur : la définition « toute copie non supprimée dont le statut n'est pas
  `lost` » compte aussi `removed` (valeur de `copy_status` que le code n'écrit
  jamais) ; l'énumération entre parenthèses ne la cite pas. Le plan suit la règle
  (« pas `lost` »), sans conséquence aujourd'hui.
