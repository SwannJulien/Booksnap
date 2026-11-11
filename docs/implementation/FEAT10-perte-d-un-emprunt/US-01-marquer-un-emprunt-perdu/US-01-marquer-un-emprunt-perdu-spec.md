# US-01 — Marquer un emprunt comme perdu

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Perte d'un livre emprunté |
| **Statut** | approved — 2026-11-02 |
| **Nature** | feature |
| **Dépend de** | — |
| **Bloque** | FEAT09 US-05 (son message de refus renvoie à ce geste) ; [US-02](../US-02-annuler-les-reservations-sans-copie/US-02-annuler-les-reservations-sans-copie-spec.md) |
| **Portée** | db + back + front |
| **Casse l'existant ?** | Non. Un nouvel état de fin d'emprunt apparaît ; les emprunts rendus et en cours ne changent pas. |

---

## Story

**En tant que** bibliothécaire ou administrateur
**je veux** marquer comme perdu l'emprunt d'un livre qui ne reviendra pas
**afin que** l'emprunt cesse de figurer parmi les emprunts en cours, que la
copie sorte du catalogue des élèves sans servir la file d'attente, et que
l'historique dise qu'elle a été perdue, pas rendue.

---

## Contexte

### Une copie empruntée ne peut pas être déclarée perdue

Le changement manuel de statut n'autorise que `available` ↔ `lost` :

```java
// server/src/main/java/net/booksnap/domain/copy/Status.java
public boolean allowsManualChangeTo(Status target) {
    return (this == available && target == lost) || (this == lost && target == available);
}
```

et le refus renvoie au seul chemin existant, en deux temps :

```java
// server/src/main/java/net/booksnap/exception/copy/CopyStatusChangeRefusedException.java:41
return transition + ": it is currently borrowed" + (borrowers.isEmpty() ? "" : " by " + borrowers)
        + ". Record its return first" + (target == Status.lost ? ", then declare it lost." : ".");
```

### Le chemin en deux temps sert la file avec une copie absente

Le retour promeut aussitôt la réservation en attente la plus ancienne :

```java
// server/src/main/java/net/booksnap/domain/borrowing/service/BorrowingServiceImpl.java:139
borrowing.setStatus(Status.returned);
borrowingRepository.saveAndFlush(borrowing);

Copy copy = borrowing.getCopy();
entityManager.refresh(copy);

Long promotedHoldId = holdService.promoteNextPendingHold(copy);
```

Si un élève attend ce livre dans cette bibliothèque, la copie passe `on_hold`
pour lui (on lui annonce un livre prêt qui n'existe pas), et la déclarer perdue
est alors refusé (« Wait until the hold is collected or has expired »).
L'historique enregistre au passage « Returned by … » pour un livre jamais
revenu.

### Ce qui existe déjà autour de la perte

| Élément | Aujourd'hui |
|---|---|
| Statuts d'un emprunt | `borrowing_status` : `borrowed`, `returned`, `overdue` (`V1__baseline_schema.sql`) |
| Trigger de retour | `fn_sync_copy_on_borrowing_update` ne réagit qu'au passage à `returned` |
| Journal | `fn_log_borrowing_event` (`V10__lifecycle_event.sql`) n'écrit que `borrowed`, `overdue`, `returned` ; tout autre changement d'un emprunt est ignoré (`RETURN NULL`) |
| Libellés de l'historique | `web/src/utils/lifecycleEventFormatter.js` : `returned` → « Returned by {Name} », `copy_status_changed` → « Status: {from} → {to} » |
| Copie `lost` | Invisible aux élèves, visible au personnel (`CatalogVisibility.includesLost`) ; non empruntable |
| Livre sans copie non perdue | Masqué des élèves : absent de la liste et de la recherche (`BookSpecifications.hasLiveCopy`), 404 sur sa fiche (`BookServiceImpl.findVisibleBook` : « A student gets a 404 for a book none of whose copies is on the shelf or could come back ») ; toujours visible au personnel |
| Retrouvée | « Update status » sur une copie `lost` → « Put it back on the shelf? » → `available`, et la file est servie (`CopyServiceImpl:192`) |
| Passage en retard | `OverdueBorrowingScheduler` ne fait passer `overdue` que des emprunts `borrowed` |
| Liste des emprunts | Vue « Loans » : les emprunts en cours seulement (`getActiveBorrowings`, `borrowed` et `overdue`), menu de ligne « Return » |
| Droits | `POST /api/v1/borrowings/*/return` : `LIBRARIAN`, `ADMIN` (`SecurityConfig`) |

Règles : [règles emprunts §2-§3](../../../business-rules/REGLES-METIER-EMPRUNTS-RESERVATIONS.md),
[règles accès §4.1](../../../business-rules/REGLES-METIER-ACCES.md),
[règles structure §5](../../../business-rules/REGLES-METIER-STRUCTURE.md),
[décisions de la feature](../README.md#décisions-valables-pour-toute-la-feature).

---

## Décisions et non-objectifs

- **L'emprunt perdu a sa propre fin, distincte de `returned`** (décision de la
  feature). L'historique affiche « Lost while borrowed by {Name} », jamais
  « Returned by ».
- **La copie devient `lost`, quel que soit son état avant l'emprunt**, `damaged`
  compris.
- **La file d'attente n'est pas servie** : aucune copie n'est revenue. Les
  réservations `pending` du livre restent `pending` et seront servies par la
  prochaine copie de ce livre qui revient dans leur bibliothèque : rien ne
  « passe » d'une copie à l'autre, puisqu'une réservation en attente ne porte
  sur aucune copie (`hold.copy_id` est nul jusqu'à la promotion). Si la copie
  est retrouvée, le geste existant « Put it back on the shelf? » la remet en
  rayon et sert la file ; l'emprunt, lui, reste perdu.
- **Les réservations qu'aucune copie ne peut plus servir sont l'affaire de
  [US-02](../US-02-annuler-les-reservations-sans-copie/US-02-annuler-les-reservations-sans-copie-spec.md).**
  Livrée seule, cette story les laisse `pending`, comme aujourd'hui.
- **Le livre dont la dernière copie est perdue disparaît du catalogue des
  élèves**, et y reste pour le personnel, qui doit pouvoir la remettre en rayon
  si elle est retrouvée. C'est déjà la règle du code (voir Contexte) ; un
  scénario la fixe.
- **Le geste est dans le menu de ligne de la vue « Loans »**, à côté de
  « Return », et seulement là. Décidé avec l'utilisateur : il n'est pas ajouté
  au menu d'une copie dans le catalogue, qui propose aujourd'hui « Return
  book » ; ce second accès pourra suivre si les bibliothécaires le demandent.
- **Le libellé est « Mark as lost »**, cohérent avec « Declare this copy lost? »
  sans laisser croire à un retour. Rejeté : « Return as lost ».
- **`LIBRARIAN` et `ADMIN`** (décision de la feature).
- **Un emprunt déjà clos (rendu ou perdu) ne peut être ni marqué perdu ni
  rendu.**
- **Le refus de déclarer perdue une copie empruntée renvoie à ce geste**, et
  non plus au chemin en deux temps (« Record its return first, then declare it
  lost. ») que la feature rejette. Décidé avec l'utilisateur au plan
  (2026-11-02). Le refus lui-même ne change pas : une copie empruntée ne se
  déclare toujours pas perdue par « Update status ». Le refus sur une copie
  `on_hold` (« Wait until the hold is collected or has expired… ») n'est pas
  touché.

**Hors périmètre de cette story** : les sanctions et le remboursement
(décision de la feature) ; le refus de désactiver un compte qui a des emprunts
en cours (FEAT09 US-05).

---

## Scénarios

### Scenario: le menu d'un emprunt en cours propose « Mark as lost »

```gherkin
Given un emprunt en cours de Clara Dupont
And un bibliothécaire sur "Loans"
When il ouvre le menu de la ligne de cet emprunt
Then le menu propose "Return" et "Mark as lost"
```

### Scenario: la confirmation dit ce qui va se passer

```gherkin
Given un emprunt en cours de Clara Dupont sur la copie "PS-0042" de "The Hobbit"
When un bibliothécaire choisit "Mark as lost" dans le menu de sa ligne
Then une modale "Mark as lost?" affiche "\"The Hobbit\" (PS-0042), borrowed by Clara Dupont, will be recorded as lost. The loan is closed and students will no longer see this copy in the catalogue."
And elle propose "Cancel" et "Mark as lost"
```

### Scenario: le bibliothécaire marque un emprunt comme perdu

```gherkin
Given la modale "Mark as lost?" de l'emprunt de Clara Dupont sur la copie "PS-0042"
When le bibliothécaire clique sur "Mark as lost"
Then l'emprunt n'apparaît plus sur "Loans", quel que soit le filtre rapide
And la copie "PS-0042" a le statut "Lost" dans la table des copies du livre
```

### Scenario: l'historique de la copie dit qu'elle a été perdue

```gherkin
Given l'emprunt de Clara Dupont sur la copie "PS-0042" marqué comme perdu
When un bibliothécaire ouvre "View history" de cette copie
Then l'historique affiche "Lost while borrowed by Clara Dupont" et "Status: Borrowed → Lost"
And il n'affiche pas "Returned by Clara Dupont"
```

### Scenario: les élèves ne voient plus la copie

```gherkin
Given l'emprunt de la copie "PS-0042" marqué comme perdu
When un élève consulte les copies de "The Hobbit"
Then "PS-0042" n'en fait pas partie
```

### Scenario: le livre dont la dernière copie est perdue sort du catalogue des élèves

```gherkin
Given "The Hobbit" n'a qu'une copie dans toute l'école, "PS-0042", empruntée par Clara Dupont
When un bibliothécaire marque cet emprunt comme perdu
Then la recherche d'un élève sur "The Hobbit" ne renvoie pas ce livre
And la fiche de "The Hobbit" demandée par un élève répond 404
And un bibliothécaire trouve toujours "The Hobbit" dans le catalogue, avec la copie "PS-0042" "Lost"
```

### Scenario: un emprunt en retard peut être marqué comme perdu

```gherkin
Given un emprunt "overdue" de Clara Dupont
When un bibliothécaire le marque comme perdu
Then l'emprunt n'apparaît plus sous le filtre "Late"
And la copie est "lost"
```

### Scenario: une copie endommagée empruntée devient perdue

```gherkin
Given un emprunt en cours d'une copie empruntée alors qu'elle était "damaged"
When un bibliothécaire le marque comme perdu
Then la copie est "lost"
```

### Scenario: la file d'attente n'est pas servie

```gherkin
Given deux copies de "The Hobbit" à Preschool, empruntées par Clara Dupont et par Emma Wilson
And une réservation "pending" de Daniel Smith pour "The Hobbit" à Preschool
When un bibliothécaire marque l'emprunt de Clara Dupont comme perdu
Then la réservation de Daniel Smith est toujours "pending", sans copie
And la copie de Clara Dupont est "lost"
```

### Scenario: la réservation est servie par l'autre copie quand elle revient

```gherkin
Given l'emprunt de Clara Dupont sur une copie de "The Hobbit" à Preschool marqué comme perdu
And la réservation "pending" de Daniel Smith pour "The Hobbit" à Preschool
When un bibliothécaire enregistre le retour de l'autre copie, empruntée par Emma Wilson
Then la réservation de Daniel Smith est "active" sur la copie d'Emma Wilson
```

### Scenario: un emprunt perdu ne passe jamais en retard

```gherkin
Given un emprunt marqué comme perdu dont la date d'échéance est passée
When le passage en retard quotidien s'exécute
Then l'emprunt est toujours perdu
And il n'apparaît pas sous le filtre "Late"
```

### Scenario: une copie perdue retrouvée revient en rayon, l'emprunt reste perdu

```gherkin
Given l'emprunt de Clara Dupont sur la copie "PS-0042" marqué comme perdu
When un bibliothécaire remet la copie en rayon par "Update status"
Then la copie est "available"
And l'emprunt n'apparaît pas sur "Loans"
And l'historique de la copie affiche toujours "Lost while borrowed by Clara Dupont"
```

### Scenario: abandonner

```gherkin
Given la modale "Mark as lost?" de l'emprunt de Clara Dupont
When le bibliothécaire clique sur "Cancel"
Then l'emprunt figure toujours sur "Loans"
And la copie est toujours "borrowed"
```

### Scenario: l'emprunt a été clos entre-temps

```gherkin
Given la modale "Mark as lost?" de l'emprunt de Clara Dupont ouverte
And l'emprunt rendu depuis un autre poste
When le bibliothécaire clique sur "Mark as lost"
Then la modale affiche "\"The Hobbit\" is not out on loan." et "Somebody has closed this loan already, so there is nothing to mark as lost."
And la copie n'est pas "lost"
```

### Scenario: l'API refuse un emprunt déjà clos

```gherkin
Given un emprunt <état>
When un bibliothécaire <geste> cet emprunt par l'API
Then la réponse est 409
And l'emprunt et la copie sont inchangés

Examples:
  | état    | geste             |
  | rendu   | marque comme perdu |
  | perdu   | marque comme perdu |
  | perdu   | rend              |
```

### Scenario: un emprunt inconnu

```gherkin
Given un bibliothécaire connecté
When il marque comme perdu par l'API un emprunt qui n'existe pas
Then la réponse est 404
```

### Scenario: un élève ne peut pas marquer un emprunt comme perdu

```gherkin
Given un utilisateur connecté de rôle "USER"
When il marque comme perdu par l'API un emprunt en cours
Then la réponse est 403
And l'emprunt est toujours en cours
```

### Scenario: déclarer perdue une copie empruntée renvoie à la perte de l'emprunt

```gherkin
Given la copie "PS-0042" de "The Hobbit" empruntée par Clara Dupont
When un bibliothécaire la déclare perdue par "Update status" dans le catalogue
Then le refus affiche "This copy of \"The Hobbit\" cannot go from borrowed to lost: it is currently borrowed by Clara Dupont. Mark the loan as lost from Borrowings."
And il n'affiche pas "Record its return first"
And la copie est toujours "borrowed"
```

---

## Critères d'acceptation

- [x] `POST /api/v1/borrowings/{id}/lost` → `200` avec l'emprunt clos et le
      statut de la copie ; `404` (`ApiError`) pour un emprunt inconnu ; `409`
      (`ApiError`, `"This loan is already closed."`) pour un emprunt rendu ou
      perdu ; `LIBRARIAN` et `ADMIN`.
- [x] `POST /api/v1/borrowings/{id}/return` sur un emprunt perdu → `409`
      (`ApiError`).
- [x] La règle est déclarée dans `SecurityConfig` et ajoutée à
      `ApiAuthorizationMatrixTest` comme le retour (`LIBRARIAN`, `ADMIN`).
- [x] L'emprunt clos, le passage de la copie à `lost` et l'entrée du journal
      sont écrits dans une même transaction.
- [x] Le journal de cycle de vie porte un type d'événement propre à la perte
      d'un emprunt, avec l'élève figé comme pour `returned`.
- [x] Textes de l'interface : entrée de menu « Mark as lost » ; modale
      « Mark as lost? » avec « "{title}" ({identificationCode}), borrowed by
      {First} {Last}, will be recorded as lost. The loan is closed and students
      will no longer see this copy in the catalogue. », boutons « Cancel » et
      « Mark as lost » ; emprunt clos entre-temps : « "{title}" is not out on
      loan. » et « Somebody has closed this loan already, so there is nothing
      to mark as lost. », bouton « Close » ; tout autre échec : « The loan
      could not be marked as lost. » ; historique : « Lost while borrowed by
      {First} {Last} » ; refus de déclarer perdue une copie empruntée : la
      phrase finale « Mark the loan as lost from Borrowings. » remplace
      « Record its return first, then declare it lost. » (`409`,
      `StatusChangeRefusedError` inchangé par ailleurs).
- [x] Un `.bru` pour l'endpoint dans `server/API/BorrowingController/`.
- [x] Les règles métier décrivent la perte d'un emprunt :
      [règles emprunts §2-§3](../../../business-rules/REGLES-METIER-EMPRUNTS-RESERVATIONS.md)
      (statut d'emprunt, statut de copie), et
      [règles structure §5](../../../business-rules/REGLES-METIER-STRUCTURE.md)
      (qui écrit `lost`).
- [x] Critères permanents :
  - [x] Chaque scénario a un test automatisé nommé `US-01: <titre du scénario>`
  - [x] Toute la suite passe (`./mvnw -q test` depuis `server/`), et
        `npm run test:e2e` dans `web/`
  - [x] `npm run lint` dans `web/` ne signale aucune nouvelle erreur
  - [x] Un nouvel endpoint a son `.bru` dans `server/API/<Controller>/`
  - [x] Un changement de schéma est un nouveau `V<n>__….sql` ; aucune migration
        appliquée n'est modifiée
  - [x] Le backend démarre avec `ddl-auto=validate`
  - [x] Commentaires de code en anglais, réduits à ce que le code ne peut pas dire

---

## Vérification de bout en bout

**Préparation** : voir la
[feature](../README.md#préparation-commune-aux-vérifications). Base
`booksnap_e2e`, backend et frontend pointés dessus, Bob Johnson
(bibliothécaire) connecté. Un livre A avec deux copies disponibles à
Preschool.

1. Bob prête une copie du livre A à Clara Dupont, l'autre à Emma Wilson, puis
   réserve le livre A pour Daniel Smith.
2. **Loans** → menu de l'emprunt de Clara : « Return » et « Mark as lost ».
3. « Mark as lost » → la modale nomme le livre A, sa copie et Clara Dupont →
   « Cancel » → l'emprunt est toujours là.
4. « Mark as lost » → « Mark as lost » → l'emprunt de Clara disparaît de
   « Loans » ; celui d'Emma est toujours là.
5. Catalogue, livre A → la copie de Clara est « Lost » ; « View history » →
   « Lost while borrowed by Clara Dupont », « Status: Borrowed → Lost », pas de
   « Returned by ».
6. Onglet des réservations → la réservation de Daniel est toujours en attente
   (« Waiting »).
7. Livre A, « Update status » sur la copie de Clara → « Put it back on the
   shelf? » → confirmer → la réservation de Daniel passe « Ready » ; « Loans »
   ne montre toujours pas l'emprunt de Clara.
8. Recharger la page, rouvrir l'historique de la copie → la perte y est
   toujours.

**Nettoyage** : rien sur `booksnap_e2e`.

---

## Points de vigilance

- **Ne pas passer par `returnBorrowing` puis un changement de statut** : c'est
  exactement le chemin que cette story remplace. Le retour promeut une
  réservation `pending` sur la copie avant qu'elle soit déclarée perdue.
- **Les triggers n'ont rien prévu pour une autre fin que `returned`** :
  `fn_sync_copy_on_borrowing_update` ne touche pas la copie, et
  `fn_log_borrowing_event` n'écrit rien (`RETURN NULL`). Sans les étendre (ou
  sans écrire la copie et le journal autrement), la perte ne laisse ni copie
  `lost` ni trace dans l'historique.
- **`returnBorrowing` ne refuse que `returned`**
  (`if (borrowing.getStatus() == Status.returned)`) : rendre un emprunt perdu
  le ferait passer `returned` et le trigger remettrait la copie `available`.
- **Les listes de statuts d'emprunt et de types d'événement sont écrites en
  dur à plusieurs endroits** (`List.of(Status.borrowed, Status.overdue)` dans
  `BorrowingServiceImpl`, `LifecycleEventType.BUSINESS`, `EVENT_LABELS` dans
  `lifecycleEventFormatter.js`) : un nouveau statut ou type absent de l'une
  d'elles s'affiche brut ou disparaît d'un filtre.
- **Un type énuméré PostgreSQL étendu dans une migration** ne peut pas servir
  dans la même transaction que son `ADD VALUE`.
- **`lifecycle_event` est en ajout seul** : les tests d'intégration qui créent
  des emprunts doivent annuler leurs écritures.
