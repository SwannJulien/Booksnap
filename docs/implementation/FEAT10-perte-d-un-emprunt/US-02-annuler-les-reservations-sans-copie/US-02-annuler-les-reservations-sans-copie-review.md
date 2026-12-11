# US-02 — Revue

[← Spec](US-02-annuler-les-reservations-sans-copie-spec.md) · [← Plan](US-02-annuler-les-reservations-sans-copie-plan.md) · [← Feature](../README.md)

| | |
|---|---|
| **Tour** | 1 — 2026-11-11 |
| **Diff revu** | arbre de travail contre `b29a706` (non commité, plus les fichiers non suivis : `V15`, `V16`, `LostPreviewResponse`, `NoCopyLeftException`, `lostPreview.bru`, le plan) |
| **Fichiers hors story** | aucun. `.claude/CLAUDE.md` (ligne `cancelled` du tableau « Hold lifecycle ») est modifié mais ignoré par git — voir N3 |
| **Verdict** | retour à build — 1 bloquant |

> La revue écrit les constats ; build remplit **Statut** quand il y répond, et le
> tour suivant les vérifie. Build ne modifie rien d'autre dans ce document.

---

## Critères décochés

Aucun. Chaque critère coché a été vérifié :

- `hold_status`/`Status`/`ACTIVE` : `V15` ajoute `cancelled` ; `Status.java` le connaît ; `ACTIVE = List.of(pending, active)` inchangé.
- `hold_cancelled` écrit par le trigger, élève figé : `V16` comparé à `V10` ligne à ligne (`diff`) — seule la branche `WHEN 'cancelled'` diffère (et la ligne `CREATE TRIGGER`, qui n'est pas recréée). Prouvé par `LostLoanTest` « the book history lists the hold cancellation after the loss » (colonnes `student_*` du journal).
- Même transaction : `cancelHoldsLeftWithoutCopy` est `Propagation.MANDATORY`, appelé depuis `markBorrowingLost` (`@Transactional`).
- `GET /holds?status=cancelled` : `LostLoanTest` « cancelled holds are listed by status and left out of the default list ».
- Refus 409 `HoldRefusedError`, `reason` distinct : `HoldTest` « the API refuses a hold where no copy is left » (`reason = no_copy_left`).
- Règles métier §3, §4, §5, §6 C : diff relu ; ligne `cancelled` présente dans `.claude/CLAUDE.md:144`.
- Lint, `.bru`, migrations, `ddl-auto=validate`, commentaires : voir ci-dessous. Aucune migration appliquée n'est modifiée (`git status` : seuls `V15`, `V16` sont nouveaux).

Critères laissés non cochés par build (aperçu de la modale, textes de l'interface,
texte du refus, tests nommés, suite + e2e) : ils dépendent de la suite e2e.
Tous les tests e2e `US-02:` de cette story passent, ce qui rend vrais l'aperçu,
les textes de l'interface, le texte du refus et les tests nommés ; « toute la
suite passe » ne l'est pas (B1). Je ne les coche pas : c'est à build de le faire.

## Lint et tests

| Niveau | Commande | Résultat |
|---|---|---|
| lint | `npm run lint` dans `web/` | 9 erreurs, 9 avertissements, 10 fichiers signalés par Prettier — **tous présents à l'identique à `HEAD`** (`class-methods-use-this`, `lit/attribute-value-entities`, `@zxing/library` ; Prettier sur `src/api/hold.js` et `copy-table-bks.js` porte sur des lignes que la story ne touche pas). Aucune nouvelle erreur. |
| intégration back | `cd server && ./mvnw -q test` | 256 / 256, exit 0 (le contexte démarre : `V15`/`V16` appliquées, `ddl-auto=validate` passe) |
| end-to-end | `npm run test:e2e` dans `web/` | 167 / 168, exit 1 — échec : `users-view.spec.js:206` « US-01: the list is paginated » (`Error: 35 active accounts already exist, expected at most 25`). Tous les tests `US-02:` passent. Voir B1. |

Avant l'e2e, un backend `:8180` et un Vite `:5180` d'un run précédent (≈ 70 min)
occupaient les ports du harnais (`reuseExistingServer: false`) ; arrêtés avec
l'accord de l'utilisateur.

Chacun des 18 scénarios a un test `US-02:` (16 au niveau prévu par la carte des
tests ; « l'historique » a en plus un test d'intégration, l'aperçu trois tests de
contrat). Chaque test lu contre ses `Then`/`And` : tous assertés, par l'entrée
nommée dans la carte des tests.

---

## Constats

### Bloquants

| # | Où | Constat | Jugé contre | Statut |
|---|---|---|---|---|
| B1 | `web/test/e2e/borrowing-view.spec.js:215-330`, `web/test/e2e/holds.spec.js:225` ; échec dans `web/test/e2e/users-view.spec.js:206` | Les nouveaux tests e2e font échouer « US-01: the list is paginated » d'une autre feature. La suite tourne avec `workers: 1`, par ordre de fichier : `borrowing-view` et `holds` passent avant `users-view`, sur la même base `booksnap_e2e`. Les tests `US-02:` insèrent 14 comptes actifs (13 dans `borrowing-view.spec.js` : `createLoan` et les élèves qui réservent ; 1 dans `holds.spec.js`). Le test de pagination refuse de démarrer au-delà de 25 comptes actifs : il en trouve 35, contre 21 sans ces 14. Rendre les deux indépendants : les tests US-02 qui créent des élèves les désactivent, ou le test de pagination se cale sur le nombre de comptes existants. | Critère permanent « Toute la suite passe … et `npm run test:e2e` dans `web/` » ; revue §6 : un check en échec est bloquant, même dans le test d'une autre story | fixed — renvoyé au rédacteur de tests. Désactiver les élèves créés déplaçait le couplage (« US-01: see deactivated accounts » échouait : Daniel Smith sortait de la page 1, les noms `Holder`/`Lender` triant avant `Smith`) ; le test de pagination complète désormais jusqu'au prochain total qui finit sur une page de 5 et vérifie chaque page. e2e 169/169 |

### À corriger

| # | Où | Constat | Jugé contre | Statut |
|---|---|---|---|---|
| S1 | `web/src/features/borrowing/mark-lost-modal-bks/mark-lost-modal-bks.js:61`, `:105` | La modale peut confirmer sans l'avertissement : « Mark as lost » est cliquable pendant que l'aperçu est en vol, et un aperçu en échec n'affiche rien (`console.error` seul). Dans les deux cas le bibliothécaire voit la modale « sans réservation » alors que le serveur annulera. Le plan l'a choisi (étape 8 : « en cas d'erreur … la confirmation reste possible », « le bouton n'attend pas l'aperçu »), mais ne le liste pas dans **Choix de conception**, et cela contredit une décision de la spec. Au minimum, distinguer « rien à annuler » de « impossible de vérifier ». | Spec, Décisions : « Le bibliothécaire est averti avant de confirmer … Rejeté : un message après coup » | fixed — « Mark as lost » désactivé tant que l'aperçu n'a pas répondu ; un aperçu en échec affiche « The holds on this book could not be checked: marking it as lost may cancel some of them. » (texte choisi par build, hors spec). Test e2e sans nom de scénario « mark as lost waits for the hold check, and says when it failed » : rouge sur l'ancienne modale (bouton actif), vert après |
| S2 | `server/src/main/java/net/booksnap/domain/borrowing/service/BorrowingServiceImpl.java:179`, `HoldServiceImpl.java:218` | Deux pertes simultanées des deux dernières copies d'une bibliothèque n'annulent rien : chaque transaction verrouille son emprunt seulement et, en READ COMMITTED, voit l'autre copie encore `borrowed`, donc « restante ». Les réservations restent `pending` pour toujours. C'est une seconde course, distincte de celle que le plan accepte (« Concurrence non couverte », `createHold`) et non listée. À accepter explicitement ou à fermer (p. ex. verrouiller les copies du livre dans la bibliothèque). | Plan, Où ça risque de casser ; spec, Décisions : « Une réservation est annulée quand sa bibliothèque n'a plus aucune copie non perdue » | fixed — `markBorrowingLost` verrouille les copies du livre dans la bibliothèque (`CopyRepository.lockByBookIdAndLibraryId`, `PESSIMISTIC_WRITE`, ordre par id) avant d'écrire la perte ; verrouiller après aurait interbloqué deux pertes (le trigger verrouille déjà la copie perdue). Deux `POST …/lost` simultanés libérés ensemble, 10 tours sur `booksnap_e2e` : sans le verrou 9/10 laissent la réservation `pending`, avec 10/10 `cancelled` |
| S3 | `server/src/main/java/net/booksnap/domain/hold/service/HoldServiceImpl.java:113` | La Javadoc de `getHolds` dit que seules les réservations `fulfilled` et `expired` sont exclues par défaut ; `cancelled` l'est aussi désormais. Le plan a mis à jour le commentaire jumeau côté front (`web/src/api/hold.js`), pas celui-ci. | `.claude/CLAUDE.md`, « Comments are the exception » (un commentaire qui reste doit être juste) | fixed — Javadoc de `getHolds` : les réservations `cancelled` sont citées |

### Notes

- **N1** — `LifecycleHistoryTest.foundCopyStaysVisibleWhenAHoldWaits` (US-05 d'une autre feature) a été modifié, alors que le plan annonçait « Tests existants que cette story change : aucun ». Le changement est rendu nécessaire par le nouveau refus `no_copy_left` (une seconde copie empruntée est ajoutée), l'intention du test est préservée, et build l'a consigné dans `NOTES.md`. À comparer avec ce que build a rapporté.
- **N2** — Le plan accepte une course connue (« Concurrence non couverte ») : une réservation dont la transaction lit la copie encore `borrowed` puis committe après la lecture de la file reste `pending`. Constatée dans le code (`createHold` ne verrouille rien), conforme au plan.
- **N3** — `.claude/` est ignoré par git (`.gitignore:64`) : la ligne `cancelled` ajoutée au tableau « Hold lifecycle » de `.claude/CLAUDE.md` n'existe que sur ce poste et ne partira pas avec le commit. Le critère est vrai localement.
- **N4** — La réponse de `POST …/lost` ne dit pas quelles réservations ont été annulées (`cancelHoldsLeftWithoutCopy` renvoie les ids, `markBorrowingLost` les ignore). Conforme à la carte des tests (« sa réponse ne change pas ») ; une réservation posée entre l'ouverture de la modale et la confirmation est donc annulée sans qu'aucun écran ne le dise, ce que la spec accepte.
- **N5** — Le plan signale déjà que `removed` compte comme copie restante (« Problèmes trouvés dans la spec ») ; c'est bien le cas (`StatusNot … lost`). Sans effet aujourd'hui : aucun code n'écrit `removed`.

### Problèmes de spec

- **P1** — Décision « Une copie restante est toute copie non supprimée dont le statut n'est pas `lost` : `available`, `borrowed`, `on_hold` ou `damaged`. Tant qu'il en reste une, la réservation attend qu'elle revienne. » Une copie `damaged` ne sert jamais une réservation : `promoteNextPendingHold` ne promeut que sur une copie `available` (`HoldServiceImpl.java:132`), une copie `damaged` rendue reste `damaged` (trigger `V14`), et aucun geste ne la remet `available` (`copy.Status.allowsManualChangeTo` n'autorise que `available ↔ lost`). Une file dont la seule copie restante est `damaged` (l'exemple « "damaged", en rayon ») attend donc pour toujours, et le refus `no_copy_left` ne s'y déclenche pas. Le code suit la spec ; c'est la règle qui est à revoir, ou à assumer jusqu'à l'existence d'une réparation.
- **P2** — La règle n'est branchée que sur la perte d'un emprunt, comme la spec le demande. D'autres gestes retirent la dernière copie d'une bibliothèque sans annuler sa file : le déplacement d'une copie vers une autre bibliothèque (`updateCopy`, `libraryId`), la suppression d'une copie (`deleteCopyById`). Exemple : Preschool a une copie `damaged` en rayon et une copie empruntée, avec une file ; l'emprunt est perdu (rien n'est annulé : la copie `damaged` reste), puis un administrateur supprime la copie `damaged` ou la déplace à Primary — la file de Preschool n'a plus aucune copie et n'est pas annulée. Le cas existait avant la story ; la spec pourrait le nommer en non-objectif, ou brancher la règle sur tout geste qui retire une copie du stock d'une bibliothèque.
