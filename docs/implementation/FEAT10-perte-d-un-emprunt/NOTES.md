# Perte d'un livre emprunté — notes

- **L'historique masque un `copy_status_changed` touchant `borrowed`/`on_hold` dès qu'un événement de `LifecycleEventType.BUSINESS` existe sur la même copie au même instant.** Un nouvel événement métier écrit dans la même transaction qu'un changement de statut de copie fait donc disparaître ce changement de l'historique, sans erreur.
  `server/src/main/java/net/booksnap/domain/lifecycle/repository/LifecycleEventRepository.java`, `NOT_A_TWIN`.
  Found: plan US-01, 2026-11-02. Affects: tout type d'événement ajouté à `BUSINESS` (perte d'un emprunt, `hold_cancelled` de US-02 si une annulation change un statut de copie).

- **La règle de repli de `SecurityConfig` est `.anyRequest().authenticated()`, pas un refus.** Un endpoint oublié dans `authorize` est ouvert à tout compte connecté, élèves compris ; rien ne le signale au démarrage.
  `server/src/main/java/net/booksnap/config/SecurityConfig.java`, `authorize`, dernière ligne.
  Found: plan US-01, 2026-11-02. Affects: chaque nouvel endpoint de la feature ; seul `ApiAuthorizationMatrixTest` le rattrape.

- **La vue que les specs appellent « Loans » est la page « Borrowings »** (route `/borrowings`), onglets « Borrowed » et « On Hold » ; la recherche de cette page porte sur l'élève (nom, email, id), jamais sur le titre.
  `web/src/views/borrowing-view/borrowing-view.js`, `QUICK_FILTERS` ; `BorrowingRepository.findByStatusInAndUserMatching`.
  Found: plan US-01, 2026-11-02. Affects: les tests e2e qui cherchent une ligne d'emprunt ou de réservation (US-02 : « l'onglet des réservations » est « On Hold »).

- **La modale de retour traduit tout 409 par « Somebody has returned it already »**, y compris pour un emprunt marqué perdu entre-temps depuis un autre poste.
  `web/src/features/borrowing/return-modal-bks/return-modal-bks.js`, `_handleConfirmYes` et `_notLoanedTpl`.
  Found: plan US-01, 2026-11-02. Affects: le texte vu au comptoir après une perte ; hors périmètre de US-01.

- **`GET /api/v1/borrowings?status=` accepte n'importe quel statut d'emprunt**, `lost` et `returned` compris : la liste « Borrowed » de l'interface n'en propose que deux, mais l'API renvoie les emprunts clos si on les demande. Sans `status`, seuls `Status.ACTIVE` sont listés.
  `BorrowingServiceImpl.getActiveBorrowings`, `BorrowingController.getBorrowings`.
  Found: build US-01, 2026-11-02. Affects: toute story qui voudrait lister les emprunts perdus (ou s'appuyer sur « l'API ne renvoie que des emprunts en cours »).

- **Dans un test d'intégration MockMvc, l'entité `Copy` reste en cache entre deux requêtes** : sans `entityManager.flush()` puis `clear()` après l'emprunt, `PUT /copies/{id}` `{"status":"lost"}` sur une copie empruntée voit encore `available` et répond 204 au lieu de refuser en 409.
  `server/src/test/java/net/booksnap/domain/borrowing/api/LostLoanTest.java` (helper d'emprunt).
  Found: build US-01, 2026-11-02. Affects: les tests d'intégration de US-02 qui enchaînent écritures de triggers et requêtes de service.

- **Dans les tests e2e, `getByRole('button', { name: 'Close' })` correspond aussi au « × » de `modal-bks`** (`aria-label="Close modal"`) : strict mode violation. Utiliser `{ name: 'Close', exact: true }` (idem pour « Cancel »).
  `web/src/components/modal-bks/modal-bks.js`, `web/test/e2e/borrowing-view.spec.js`.
  Found: build US-01, 2026-11-02. Affects: les tests e2e de modales de US-02.

- **Tous les événements du journal écrits dans une même transaction ont le même `occurred_at`** (`DEFAULT now()`, l'heure de début de transaction) ; l'historique les départage par `id`, c'est-à-dire par l'ordre dans lequel les triggers ont tiré — l'ordre des flushes côté service.
  `V10__lifecycle_event.sql`, `lifecycle_event.occurred_at` ; `LifecycleEventRepository.findBookTimeline`, `ORDER BY e.occurredAt, e.id`.
  Found: plan US-02, 2026-11-11. Affects: tout geste qui écrit plusieurs événements (perte puis annulation des réservations) et veut un ordre précis dans l'historique.

- **Dans un test d'intégration `@Transactional`, des réservations insérées par SQL sans `created_date` explicite ont toutes la même date** (`CURRENT_TIMESTAMP` est figé pour la transaction) : l'ordre de la file devient indéterminé.
  `LostLoanTest.insertPendingHold` ; `HoldRepository.findFirstByBookIdAndLibraryIdAndStatusOrderByCreatedDateAsc`.
  Found: plan US-02, 2026-11-11. Affects: tout test qui vérifie l'ordre de la file.

- **Le bibliothécaire peut réserver depuis une copie `lost`** : `copy-table-bks` offre « Hold a book » dès que la bibliothèque n'a pas de copie `available`, et `createHold` ne refuse qu'une copie supprimée. La réservation est posée dans la bibliothèque de la copie perdue, même si plus aucune copie n'y peut la servir.
  `web/src/features/copy/copy-table-bks/copy-table-bks.js`, `libraryHasAvailableCopy` ; `HoldServiceImpl.createHold`, `findByIdAndDeletedAtIsNull`.
  Found: plan US-02, 2026-11-11. Affects: US-02 (une réservation reposée après l'annulation reste en attente pour toujours).


- **Une réservation posée depuis une copie `lost` est refusée (409 `no_copy_left`) dès qu'aucune autre copie non perdue ne reste à la bibliothèque.** Une fixture « copie unique mise `lost`, puis réservation » ne passe plus ; il faut une seconde copie empruntée (si elle est `available`, c'est `copy_available`).
  `HoldServiceImpl.createHold`, `hasCopyLeftBesides` ; `LifecycleHistoryTest.foundCopyStaysVisibleWhenAHoldWaits` (US-05 d'une autre feature, réécrit par cette story).
  Found: build US-02, 2026-11-11. Affects: tout test qui réserve depuis une copie perdue ; l'entrée « Le bibliothécaire peut réserver depuis une copie `lost` » ci-dessus n'est plus vraie là où plus aucune copie ne reste.

- **Une copie `damaged` ne sert jamais une réservation** : la promotion ne vise qu'une copie `available`, une copie `damaged` rendue reste `damaged`, et « Update status » n'autorise que `available ↔ lost` — rien ne remet une copie `damaged` en `available`. Elle reste prêtable à n'importe qui (`isBorrowable`), hors file.
  `HoldServiceImpl.promoteNextPendingHold` ; `copy.Status.allowsManualChangeTo`, `isBorrowable` ; `V14__borrowing_lost_triggers.sql` (retour d'une copie `pre_borrow_copy_status = 'damaged'`).
  Found: review US-02, 2026-11-11. Affects: toute règle qui compte une copie `damaged` comme pouvant servir une file (définition de la « copie restante » de US-02).

- **Le test e2e « US-01: the list is paginated » refuse de démarrer au-delà de 25 comptes actifs dans `booksnap_e2e`**, et la suite tourne avec un seul worker, par ordre de fichier : chaque élève actif créé par un test de `borrowing-view.spec.js` ou `holds.spec.js` (qui passent avant) compte contre cette limite.
  `web/test/e2e/users-view.spec.js:206` ; `web/playwright.config.js`, `workers: 1`.
  Found: review US-02, 2026-11-11. Affects: tout nouveau test e2e qui insère des comptes actifs.

- **`markBorrowingLost` verrouille toutes les copies du livre dans la bibliothèque de l'emprunt, par id, *avant* d'écrire la perte.** Sans ce verrou, deux pertes simultanées des deux dernières copies voyaient chacune l'autre « restante » et n'annulaient rien. Le placer après le `saveAndFlush` interbloquerait deux pertes : le trigger a déjà verrouillé la copie perdue.
  `BorrowingServiceImpl.markBorrowingLost` ; `CopyRepository.lockByBookIdAndLibraryId`.
  Found: build US-02, 2026-11-14. Affects: tout geste qui verrouille des copies après une écriture qui fire un trigger de copie (retour, perte, réservation) — prendre les verrous de copie d'abord, dans le même ordre.
