# Tableau de bord de la page d'accueil — notes

- **Un 403 sur n'importe quel appel d'API affiche à l'utilisateur « You do not have permission to do that ». Une requête réservée au personnel envoyée depuis une page qu'un élève peut ouvrir (l'accueil) lui montre donc ce message.**
  `web/src/api/http.js`, `announceRefusal` → `ACCESS_DENIED_EVENT`.
  Trouvé : plan US-01, 2026-12-13. Concerne : chaque section du tableau de bord (US-02 à US-04) ; ses requêtes ne doivent jamais partir pour un élève.

- **Tout `INSERT` dans `borrowing` passe la copie à `borrowed`, quel que soit le statut inséré (`returned`, `lost` compris).**
  `server/src/main/resources/db/migration/V1__baseline_schema.sql`, `fn_sync_copy_on_borrowing_insert` / `trg_borrowing_insert`.
  Trouvé : plan US-01, 2026-12-13. Concerne : les tests qui fabriquent un historique d'emprunts en SQL (US-03, US-04) et comptent aussi des copies.

- **La base `booksnap_e2e` est partagée par tous les fichiers de spec d'une exécution, et d'autres specs y créent emprunts, copies et bibliothèques : aucun chiffre absolu n'est stable sur « All libraries », Preschool ou Primary.**
  `web/playwright.config.js` (`workers: 1`), `web/test/e2e/support/global-setup.js`.
  Trouvé : plan US-01, 2026-12-13. Concerne : tout test de bout en bout du tableau de bord ; travailler sur une bibliothèque créée par le test, ou par différence.

- **`GET /api/v1/libraries` renvoie déjà les bibliothèques triées par nom sans tenir compte de la casse ; le tri en base ne le ferait pas (musl, octet par octet).**
  `server/src/main/java/net/booksnap/domain/library/repository/LibraryRepository.java`, `findAllOrderByNameIgnoreCase`.
  Trouvé : plan US-01, 2026-12-13. Concerne : tout tri par nom dans les classements (US-03 par titre, US-04 par nom d'élève).

- **Une bibliothèque créée par un test de bout en bout ne doit pas contenir « Preschool » ni « Primary » dans son nom : `loan-rules.spec.js` retrouve ses lignes par sous-chaîne et échoue en mode strict dès qu'une autre bibliothèque correspond.**
  `web/test/e2e/loan-rules.spec.js`, `getByRole('listitem').filter({ hasText: 'Preschool' })`.
  Trouvé : build US-01, 2026-12-13. Concerne : les tests de US-02 à US-04 qui créent leurs bibliothèques (`Dashboard First`, `Dashboard Second`… dans `dashboard.spec.js`).

- **Redémarrer le backend pendant un parcours manuel ne passe pas par `run-e2e-backend.sh` : ce script recrée `booksnap_e2e` et efface l'état préparé. Relancer seulement sa dernière commande (`./mvnw -q spring-boot:run` avec les mêmes arguments, depuis `server/`).**
  `server/scripts/run-e2e-backend.sh`, appel à `recreate-e2e-db.sh`.
  Trouvé : build US-01, 2026-12-13. Concerne : toute vérification qui recule une échéance puis redémarre pour déclencher `OverdueBorrowingScheduler` (US-02).

- **`npm run lint` sort en code 1 dès `HEAD` (`79f03e8`) : ESLint ne signale aucune erreur, mais `prettier --check` refuse cinq fichiers qu'aucune story de la feature ne touche. Le critère « aucune nouvelle erreur » se juge donc fichier par fichier, pas sur le code de sortie.**
  `web/src/api/hold.js`, `web/src/booksnap-app.js`, `web/src/features/borrowing/loan-modal-bks/loan-modal-bks.js`, `web/src/features/copy/copy-section-modal-bks/copy-section-modal-bks.js`, `web/web-dev-server.config.js`.
  Trouvé : review US-01, 2026-12-13. Concerne : la vérification du lint de chaque story (US-02 à US-04).

- **Vaadin Router réutilise l'élément d'une vue quand on navigue entre deux adresses de la même route (`/borrowings?status=overdue` → `/borrowings` depuis le menu) : ni le constructeur ni `connectedCallback` ne repassent, seuls `location` et `onBeforeEnter` / `onAfterEnter` sont rappelés. Une vue qui lit son adresse doit la lire là.**
  `web/node_modules/@vaadin/router/dist/router.js`, `#isReusableElement` et `__skipAttach`.
  Trouvé : plan US-02, 2026-12-14. Concerne : toute vue qui s'ouvre depuis une adresse paramétrée (Borrowings filtrée sur « Late »).

- **`formatDate` affiche le jour sur deux chiffres : `2024-03-03` → « Mar 03, 2024 », pas « Mar 3, 2024 ». C'est `formatDay` qui donne « Mar 3, 2024 ».**
  `web/src/utils/dateFormatter.js`, `formatDate` (`day: '2-digit'`) / `formatDay` (`day: 'numeric'`).
  Trouvé : plan US-02, 2026-12-14. Concerne : US-03, dont la spec attend « Last borrowed Mar 3, 2024 » formaté par `formatDate` ; tout test qui écrit une date au jour < 10.

- **Quand Vaadin Router réutilise l'élément d'une vue (deux adresses de la même route), il appelle `onBeforeEnter` sur un élément neuf, jamais attaché, puis le jette : l'élément à l'écran ne reçoit que `location`. `onBeforeEnter` ne s'applique donc qu'à une vue nouvellement créée ; sur l'élément réutilisé, rien ne change.** Cela précise l'entrée du plan US-02 sur le routeur, qui dit que `onBeforeEnter` est rappelé.
  `web/node_modules/@vaadin/router/dist/router.js`, `__skipAttach` : `#runOnBeforeEnterCallbacks(…, newChain[i])` puis `#copyUnchangedElements`. Vérifié dans le navigateur : appel sur une instance `isConnected === false`, `_status` de la vue affichée inchangé.
  Trouvé : build US-02, 2026-12-14. Concerne : toute vue qui voudrait réagir à un changement d'adresse sans changer de route — il faut écouter `vaadin-router-location-changed` ou lire `location` dans `updated`, pas `onBeforeEnter`.

- **La base de dev, sur laquelle tournent les tests d'intégration, contient de vrais emprunts (27 au 2026-12-14, datés du 2026-09-24 au 2026-11-28) : un test qui interroge « All libraries » sur une période de 2026 les compte. L'année 2054 a le même calendrier que 2026 (le 2054-12-13 est un dimanche) ; y fixer le jour et y dater les emprunts isole le test.**
  `server/src/test/java/net/booksnap/domain/dashboard/api/DashboardTest.java` (`@SpringBootTest` sur la base de dev, `.claude/CLAUDE.md`) ; `SELECT count(*), min(start_date), max(start_date) FROM borrowing`.
  Trouvé : plan US-03, 2026-12-14. Concerne : les tests d'intégration des statistiques sur une période (US-03, US-04) qui lisent sans `libraryId`.

- **Une copie ne peut porter qu'un emprunt `borrowed` ou `overdue` à la fois (index unique partiel) : un test qui fabrique plusieurs emprunts en cours doit les répartir sur des copies distinctes ; les `returned` et `lost` peuvent partager une copie.**
  `server/src/main/resources/db/migration/V1__baseline_schema.sql`, `uq_borrowing_one_active_per_copy`.
  Trouvé : plan US-03, 2026-12-14. Concerne : les tests qui fabriquent un historique d'emprunts (US-03, US-04).

- **Un `@RequestParam` requis absent renvoie 500, pas 400 : `GlobalExceptionHandler` n'a pas de handler pour `MissingServletRequestParameterException`, qui tombe dans `handleGeneralException`. Un paramètre d'enum invalide, lui, renvoie bien 400 (`handleArgumentTypeMismatch`).**
  `server/src/main/java/net/booksnap/exception/GlobalExceptionHandler.java`, `handleGeneralException` / `handleArgumentTypeMismatch`.
  Trouvé : plan US-03, 2026-12-14. Concerne : le paramètre `period` des statistiques (US-03 lui donne `defaultValue = "month"`, US-04 doit faire de même) ; défaut existant sur les `@RequestParam` requis de `UserController` (`q`), `GenreController` (`q`) et `CoverController` (`isbn`).

- **`DashboardTest` remplace l'horloge par `@MockitoBean Clock` : tout test de cette classe qui appelle un endpoint de statistiques sans avoir fixé le jour (`today(…)`) obtient un 500, `LocalDate.now(clock)` recevant un `instant()` nul du mock non stubbé. Les endpoints qui ne lisent pas l'horloge (`/counters`, `/overdue-loans`) n'en dépendent pas.**
  `server/src/test/java/net/booksnap/domain/dashboard/api/DashboardTest.java`, champ `clock` et helper `today` ; `DashboardServiceImpl.getBookStatistics`.
  Trouvé : review US-03, 2026-12-14. Concerne : les tests d'intégration de US-04, qui liront la même horloge.
