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

