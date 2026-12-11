# US-02 — Annuler les réservations que plus aucune copie ne peut servir

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Perte d'un livre emprunté |
| **Statut** | approved |
| **Nature** | feature |
| **Dépend de** | [US-01](../US-01-marquer-un-emprunt-perdu/US-01-marquer-un-emprunt-perdu-spec.md) |
| **Bloque** | — |
| **Portée** | db + back + front |
| **Casse l'existant ?** | À la marge. Un nouvel état de réservation apparaît ; les réservations existantes ne changent pas. Une réservation dans une bibliothèque où toutes les copies du livre sont perdues, acceptée aujourd'hui, est désormais refusée. |

---

## Story

**En tant que** bibliothécaire ou administrateur
**je veux** que marquer un emprunt comme perdu annule les réservations en
attente que plus aucune copie de leur bibliothèque ne pourra servir, et en être
averti avant de confirmer, puis qu'on ne puisse plus réserver ce livre dans
une bibliothèque où il n'en reste aucune copie
**afin qu'**aucun élève ne reste en file pour un livre qui ne reviendra pas, et
que je puisse le prévenir moi-même en attendant les notifications par e-mail.

---

## Contexte

### Une réservation en attente vise un livre dans une bibliothèque, jamais une copie

```java
// server/src/main/java/net/booksnap/domain/hold/service/HoldServiceImpl.java:51
/**
 * Queues a student for the book of the given copy, at that copy's library. [...]
 * The hold is created 'pending' with no copy attached — a copy is
 * only assigned later, when one is returned and this hold reaches the head of the queue
 * (see #promoteNextPendingHold).
 */
```

La promotion cherche la plus ancienne réservation `pending` du livre **dans la
bibliothèque de la copie rendue**
(`findFirstByBookIdAndLibraryIdAndStatusOrderByCreatedDateAsc`). Une copie du
même livre dans une autre bibliothèque ne sert jamais cette réservation.

### Aujourd'hui, une réservation sans copie attend indéfiniment

Quand US-01 rend `lost` la dernière copie non perdue d'un livre dans une
bibliothèque, ses réservations `pending` ne peuvent plus être servies.
L'expiration d'une réservation `pending` au bout de 5 semaines est
« *définie* — CLAUDE.md — *non branchée* »
([règles emprunts §7](../../../business-rules/REGLES-METIER-EMPRUNTS-RESERVATIONS.md#7-constantes-de-temps)) :
`HoldExpirationScheduler` ne fait expirer que les réservations `active`
(`findIdsByStatusAndEndDateBefore(Status.active, …)`). Ces réservations restent
donc « Waiting » pour toujours.

### Aujourd'hui, on peut réserver depuis une copie perdue

Le menu d'une ligne de copie du catalogue offre « Hold a book » dès que la
bibliothèque de la copie n'a aucune copie `available`, copies `lost` comprises :

```js
// web/src/features/copy/copy-table-bks/copy-table-bks.js, _getDropdownOptions
const libraryHasAvailableCopy = this.copies?.some(
  c =>
    c.library?.id === copy.library?.id &&
    c.status?.toLowerCase() === 'available',
);
// ...
...(!libraryHasAvailableCopy ? [{ action: 'hold-book', label: 'Hold a book', ... }] : []),
```

Et `HoldServiceImpl.createHold` ne refuse qu'une copie supprimée
(`copyRepository.findByIdAndDeletedAtIsNull`), une copie `available` dans la
bibliothèque (`BookHasAvailableCopyException`, 409, `reason: copy_available`,
« A copy of this book is available at {library}: borrow it instead. ») et un
doublon (`HoldAlreadyExistsException`, 409, `reason: duplicate_hold`). Une fois
les réservations annulées, le bibliothécaire peut donc en poser une nouvelle
depuis « PS-0042 », perdue : elle attendrait à Preschool pour toujours. La
modale de réservation (`hold-modal-bks`) traduit chaque `reason` en message.

### Ce qui existe autour des états de réservation

| Élément | Aujourd'hui |
|---|---|
| États | `hold_status` : `pending`, `active`, `expired`, `fulfilled` (`V1__baseline_schema.sql`) ; `Status.ACTIVE = List.of(pending, active)` côté Java |
| Une seule réservation par élève et par livre | Index unique `uq_hold_one_active_per_user_book` sur `(user_id, book_id)` limité à `pending` et `active` |
| Journal | `fn_log_hold_event` (`V10__lifecycle_event.sql`) : `hold_placed`, `hold_promoted`, `hold_expired`, `hold_fulfilled` ; tout autre changement d'état ne produit pas d'événement (`event IS NULL` → `RETURN NULL`). Une réservation `pending` n'a pas de copie : son événement n'apparaît que dans l'historique du livre |
| Libellés de l'historique | `web/src/utils/lifecycleEventFormatter.js` : `hold_expired` → « Hold expired: {Name} » |
| Onglet des réservations | Filtres « All Holds » (`pending` et `active`, `HoldServiceImpl.getHolds`), « Ready », « Waiting », « Expired » ; pastille par `_holdStatusTpl` : `active` → « Ready », `expired` → « Expired », **tout le reste → « Waiting »** |
| Notifications | `notification_type` : `hold_ready`, `hold_follow_up`, `hold_expired`… ; aucun envoi n'est branché (`// TODO: notify the user (hold_ready) once NotificationService exists`) |

Règles : [règles emprunts §4](../../../business-rules/REGLES-METIER-EMPRUNTS-RESERVATIONS.md#4-réservations-hold),
tableau « Hold lifecycle » de `.claude/CLAUDE.md`,
[décisions de la feature](../README.md#décisions-valables-pour-toute-la-feature),
glossaire : [Cancelled hold, Hold](../../../GLOSSARY.md).

---

## Décisions et non-objectifs

- **Une réservation est annulée quand sa bibliothèque n'a plus aucune copie
  non perdue du livre**, même si une autre bibliothèque en a encore. La file est
  tenue par bibliothèque : une copie ailleurs ne la servira jamais. Rejeté :
  n'annuler que lorsque l'école entière n'a plus de copie, ce qui laisserait en
  attente pour toujours une réservation de Preschool dont le livre ne reste
  qu'à Primary.
- **Une copie restante est toute copie non supprimée dont le statut n'est pas
  `lost`** : `available`, `borrowed`, `on_hold` ou `damaged`. Tant qu'il en
  reste une, la réservation attend qu'elle revienne ; rien ne « passe » d'une
  copie à l'autre (US-01).
- **Seules les réservations `pending` sont annulées.** Une réservation `active`
  a sa copie, `on_hold`, qui n'est pas celle qui est perdue.
- **Un nouvel état, `cancelled`**, et non `expired`. « Expired » veut dire que
  la fenêtre de retrait ou l'attente a expiré ; ici, la réservation est retirée
  exprès. L'état est générique : l'annulation par l'élève lui-même (feature
  future) le réutilisera. La cause n'est pas stockée sur la réservation :
  l'événement de perte qui précède l'annulation dans l'historique la donne.
- **Le bibliothécaire est averti avant de confirmer**, dans la modale
  « Mark as lost? » de US-01, qui nomme les élèves concernés. Il peut encore
  abandonner. Rejeté : un message après coup, qui informe quand il n'est plus
  temps d'abandonner.
- **Les réservations annulées sont celles qui sont en attente au moment de la
  confirmation**, pas à l'ouverture de la modale. Une réservation posée entre
  les deux est annulée aussi, sans avoir été annoncée.
- **Une copie retrouvée ne rétablit rien** : remise en rayon par « Put it back
  on the shelf? », elle redevient `available` ; les réservations annulées le
  restent. Les élèves réservent à nouveau.
- **L'annulation fait partie de la perte** : même transaction que l'emprunt
  clos et la copie `lost`. Si l'une échoue, rien n'est écrit.
- **Une réservation est refusée dans une bibliothèque où il ne reste aucune
  copie non perdue du livre**, avec la même définition de « copie restante »
  que pour l'annulation. Sans ce refus, l'annulation se défait en un clic.
  Une copie perdue reste un point de départ valable là où une autre copie
  reste : la réservation rejoint la file que cette copie servira.
- **Le menu suit la règle du serveur** : « Hold a book » disparaît de toutes
  les lignes d'une bibliothèque où toutes les copies du livre sont perdues, et
  reste sur une copie perdue là où une autre copie reste. Rejeté : le masquer
  sur toute copie perdue, plus strict que le serveur.

**Hors périmètre de cette story** : la notification de l'élève par e-mail
(feature ultérieure ; `notification_type` n'est pas étendu ici) ; l'annulation
d'une réservation par l'élève ; l'annulation manuelle d'une réservation par le
bibliothécaire ; l'expiration des réservations `pending` au bout de 5 semaines.

---

## Scénarios

Sauf mention contraire : « The Hobbit » n'a, à Preschool, qu'une copie,
« PS-0042 », empruntée par Clara Dupont, et un bibliothécaire est connecté.

### Scenario: la modale annonce l'annulation d'une réservation

```gherkin
Given une réservation "pending" de Daniel Smith pour "The Hobbit" à Preschool
When le bibliothécaire choisit "Mark as lost" sur l'emprunt de Clara Dupont
Then la modale "Mark as lost?" affiche, sous la description de la perte, "No copy of \"The Hobbit\" is left at Preschool: the hold of Daniel Smith will be cancelled."
```

### Scenario: la modale nomme toutes les réservations annulées, dans l'ordre de la file

```gherkin
Given des réservations "pending" pour "The Hobbit" à Preschool de Daniel Smith, puis d'Emma Wilson, puis de Frank Brown, posées dans cet ordre
When le bibliothécaire choisit "Mark as lost" sur l'emprunt de Clara Dupont
Then la modale affiche "No copy of \"The Hobbit\" is left at Preschool: the holds of Daniel Smith, Emma Wilson and Frank Brown will be cancelled."
```

### Scenario: confirmer annule les réservations

```gherkin
Given une réservation "pending" de Daniel Smith pour "The Hobbit" à Preschool
And la modale "Mark as lost?" de l'emprunt de Clara Dupont
When le bibliothécaire clique sur "Mark as lost"
Then la réservation de Daniel Smith a la pastille "Cancelled" sous le filtre "Cancelled" de l'onglet des réservations
And elle n'apparaît ni sous "All Holds" ni sous "Waiting"
```

### Scenario: l'historique du livre dit que la réservation a été annulée

```gherkin
Given la réservation de Daniel Smith annulée par la perte de "PS-0042"
When le bibliothécaire ouvre l'historique de "The Hobbit"
Then l'historique affiche "Lost while borrowed by Clara Dupont" puis "Hold cancelled: Daniel Smith"
And il n'affiche pas "Hold expired: Daniel Smith"
```

### Scenario: une autre copie reste à la bibliothèque, rien n'est annulé

```gherkin
Given une seconde copie de "The Hobbit" à Preschool, <statut>
And une réservation "pending" de Daniel Smith pour "The Hobbit" à Preschool
When le bibliothécaire marque l'emprunt de Clara Dupont comme perdu
Then la modale n'annonce aucune annulation
And la réservation de Daniel Smith est toujours "pending"

Examples:
  | statut                                        |
  | empruntée par Emma Wilson                     |
  | "damaged", en rayon                           |
  | "on_hold" pour la réservation active de Frank Brown |
```

### Scenario: une copie dans une autre bibliothèque n'empêche pas l'annulation

```gherkin
Given une copie disponible de "The Hobbit" à Primary
And une réservation "pending" de Daniel Smith pour "The Hobbit" à Preschool
When le bibliothécaire marque l'emprunt de Clara Dupont comme perdu
Then la réservation de Daniel Smith est "cancelled"
```

### Scenario: les réservations des autres bibliothèques ne sont pas touchées

```gherkin
Given une copie de "The Hobbit" à Primary, empruntée par Emma Wilson
And une réservation "pending" de Daniel Smith pour "The Hobbit" à Primary
When le bibliothécaire marque l'emprunt de Clara Dupont comme perdu
Then la modale n'annonce aucune annulation
And la réservation de Daniel Smith est toujours "pending"
```

### Scenario: la réservation active d'une autre copie n'est pas touchée

```gherkin
Given une seconde copie de "The Hobbit" à Preschool, "on_hold" pour la réservation "active" de Frank Brown
When le bibliothécaire marque l'emprunt de Clara Dupont comme perdu
Then la réservation de Frank Brown est toujours "active" sur sa copie
```

### Scenario: sans réservation, la modale n'annonce rien

```gherkin
Given aucune réservation pour "The Hobbit"
When le bibliothécaire choisit "Mark as lost" sur l'emprunt de Clara Dupont
Then la modale "Mark as lost?" n'affiche que la description de la perte
```

### Scenario: abandonner ne touche pas aux réservations

```gherkin
Given une réservation "pending" de Daniel Smith pour "The Hobbit" à Preschool
And la modale "Mark as lost?" de l'emprunt de Clara Dupont, qui annonce son annulation
When le bibliothécaire clique sur "Cancel"
Then la réservation de Daniel Smith est toujours "pending"
```

### Scenario: une réservation posée pendant la confirmation est annulée aussi

```gherkin
Given la modale "Mark as lost?" de l'emprunt de Clara Dupont ouverte, sans annulation annoncée
And une réservation "pending" d'Emma Wilson pour "The Hobbit" à Preschool posée depuis un autre poste
When le bibliothécaire clique sur "Mark as lost"
Then la réservation d'Emma Wilson est "cancelled"
```

### Scenario: une copie retrouvée ne rétablit pas les réservations annulées

```gherkin
Given la réservation de Daniel Smith annulée par la perte de "PS-0042"
When le bibliothécaire remet "PS-0042" en rayon par "Update status"
Then "PS-0042" est "available"
And la réservation de Daniel Smith est toujours "cancelled"
```

### Scenario: l'élève dont la réservation a été annulée peut réserver à nouveau

```gherkin
Given la réservation de Daniel Smith pour "The Hobbit" à Preschool annulée par la perte de "PS-0042"
And une copie de "The Hobbit" à Primary, empruntée par Emma Wilson
When un bibliothécaire réserve "The Hobbit" pour Daniel Smith depuis la copie de Primary
Then la réservation est créée, "pending", à Primary
```

### Scenario: le menu n'offre plus de réserver là où il ne reste aucune copie

```gherkin
Given "PS-0042" marquée perdue avec l'emprunt de Clara Dupont
When le bibliothécaire ouvre le menu de la ligne "PS-0042" dans le catalogue
Then le menu n'offre pas "Hold a book"
```

### Scenario: une copie perdue offre encore de réserver là où une autre copie reste

```gherkin
Given une seconde copie de "The Hobbit" à Preschool, "PS-0043", empruntée par Emma Wilson
And "PS-0042" marquée perdue avec l'emprunt de Clara Dupont
When le bibliothécaire ouvre le menu de la ligne "PS-0042" dans le catalogue
Then le menu offre "Hold a book"
```

### Scenario: l'API refuse une réservation là où il ne reste aucune copie

```gherkin
Given "PS-0042" marquée perdue avec l'emprunt de Clara Dupont
When un bibliothécaire réserve "The Hobbit" pour Daniel Smith depuis "PS-0042" par l'API
Then la réponse est 409, avec le message "No copy of this book is left at Preschool: it cannot be held there."
And aucune réservation de Daniel Smith pour "The Hobbit" n'existe
```

### Scenario: la modale de réservation signale que la dernière copie a été perdue entre-temps

```gherkin
Given la modale de réservation ouverte depuis "PS-0042", empruntée par Clara Dupont, Daniel Smith choisi
And l'emprunt de Clara Dupont marqué perdu depuis un autre poste
When le bibliothécaire confirme la réservation
Then la modale affiche "No copy of this book is left at Preschool: it cannot be held there."
And aucune réservation de Daniel Smith pour "The Hobbit" n'existe
```

### Scenario: l'API refuse de marquer la perte, aucune réservation n'est annulée

```gherkin
Given une réservation "pending" de Daniel Smith pour "The Hobbit" à Preschool
And l'emprunt de Clara Dupont déjà rendu
When le bibliothécaire marque cet emprunt comme perdu par l'API
Then la réponse est 409
And la réservation de Daniel Smith n'est pas "cancelled"
```

---

## Critères d'acceptation

- [x] `hold_status` gagne `cancelled` par une nouvelle migration ; le type Java
      `net.booksnap.domain.hold.Status` le connaît ; `Status.ACTIVE` reste
      `pending`, `active`.
- [x] Le journal de cycle de vie porte un type d'événement `hold_cancelled`,
      écrit par le trigger des réservations, avec l'élève figé comme pour
      `hold_expired`.
- [x] La modale obtient du backend, avant la confirmation, les élèves dont la
      réservation serait annulée (contrat choisi au plan, documenté dans un
      `.bru` de `server/API/`).
- [x] L'annulation est écrite dans la même transaction que la perte de
      l'emprunt (US-01).
- [x] `GET /api/v1/holds?status=cancelled` renvoie les réservations annulées ;
      sans `status`, elles sont exclues comme `expired` et `fulfilled`.
- [x] Textes de l'interface :
  - paragraphe de la modale, une réservation : « No copy of "{title}" is left
    at {library}: the hold of {First} {Last} will be cancelled. » ;
  - plusieurs réservations : « No copy of "{title}" is left at {library}: the
    holds of {First} {Last}, … and {First} {Last} will be cancelled. », dans
    l'ordre de la file (`created_date`), virgules puis « and » avant le dernier ;
  - pastille et filtre de l'onglet des réservations : « Cancelled » ;
  - historique : « Hold cancelled: {First} {Last} ».
- [x] Le refus d'une réservation sans copie restante est un 409 de la même
      forme que les refus existants (`HoldRefusedError`), avec un `reason`
      distinct de `copy_available` et `duplicate_hold`.
- [x] Texte du refus : « No copy of this book is left at {library}: it cannot
      be held there. »
- [x] Les règles métier décrivent l'état `cancelled` et sa cause :
      [règles emprunts §4](../../../business-rules/REGLES-METIER-EMPRUNTS-RESERVATIONS.md#4-réservations-hold)
      (statuts, cycle de vie, règles de création d'une réservation) ; le tableau « Hold lifecycle » de
      `.claude/CLAUDE.md` a une ligne `cancelled`.
- [x] Critères permanents :
  - [x] Chaque scénario a un test automatisé nommé `US-02: <titre du scénario>`
  - [x] Toute la suite passe (`./mvnw -q test` depuis `server/`), et
        `npm run test:e2e` dans `web/`
  - [x] `npm run lint` dans `web/` ne signale aucune nouvelle erreur
  - [x] Un nouvel endpoint a son `.bru` dans `server/API/<Controller>/` ; un
        contrat modifié met à jour l'existant
  - [x] Un changement de schéma est un nouveau `V<n>__….sql` ; aucune migration
        appliquée n'est modifiée
  - [x] Le backend démarre avec `ddl-auto=validate`
  - [x] Commentaires de code en anglais, réduits à ce que le code ne peut pas dire

---

## Vérification de bout en bout

**Préparation** : voir la
[feature](../README.md#préparation-commune-aux-vérifications). Base
`booksnap_e2e`, backend et frontend pointés dessus, Bob Johnson
(bibliothécaire) connecté. Un livre A avec une seule copie à Preschool et une
copie disponible à Primary ; un livre B avec deux copies disponibles à
Preschool.

1. Bob prête la copie de Preschool du livre A à Clara Dupont, puis réserve le
   livre A à Preschool pour Daniel Smith, puis pour Emma Wilson.
2. Bob prête les deux copies du livre B, à Clara Dupont et à Frank Brown, puis
   réserve le livre B à Preschool pour Daniel Smith.
3. **Loans** → « Mark as lost » sur l'emprunt du livre A de Clara → la modale
   annonce « No copy of "A" is left at Preschool: the holds of Daniel Smith and
   Emma Wilson will be cancelled. » → « Cancel ».
4. Onglet des réservations → les deux réservations du livre A sont toujours
   « Waiting ».
5. **Loans** → « Mark as lost » sur l'emprunt du livre A de Clara → « Mark as
   lost ».
6. Onglet des réservations → filtre « Cancelled » : Daniel et Emma pour le
   livre A, pastille « Cancelled » ; « All Holds » ne les montre plus.
7. Catalogue, livre A → historique : « Lost while borrowed by Clara Dupont »,
   puis « Hold cancelled: Daniel Smith » et « Hold cancelled: Emma Wilson ».
8. Catalogue, livre A, copies : le menu de la copie perdue de Preschool
   n'offre pas « Hold a book ».
9. **Loans** → « Mark as lost » sur l'emprunt du livre B de Clara → la modale
   n'annonce aucune annulation → « Mark as lost » → la réservation du livre B
   de Daniel est toujours « Waiting ».
10. Catalogue, livre B, copies : le menu de la copie perdue offre « Hold a
    book » (l'autre copie, empruntée par Frank, reste à Preschool) → fermer
    le menu sans réserver.
11. Livre A, « Update status » sur la copie de Preschool → « Put it back on the
   shelf? » → confirmer → les réservations de Daniel et d'Emma sont toujours
   « Cancelled ».

**Nettoyage** : rien sur `booksnap_e2e`.

---

## Points de vigilance

- **Compter les copies restantes après l'écriture de la perte, ou en excluant
  la copie perdue.** Avant que l'emprunt perdu atteigne la base, la copie est
  encore `borrowed` : un comptage naïf la trouve « restante » et n'annule rien.
  C'est le même piège d'ordre de flush que le retour suivi d'une promotion
  (`.claude/CLAUDE.md`, « flush order determines the final status »).
- **`_holdStatusTpl` affiche « Waiting » pour tout état inconnu** : sans cas
  `cancelled`, une réservation annulée apparaît en attente, sans erreur.
- **`fn_log_hold_event` ignore en silence les états qu'il ne connaît pas** :
  sans branche `cancelled`, l'annulation ne laisse aucune trace dans
  l'historique.
- **Un type énuméré PostgreSQL étendu dans une migration** ne peut pas servir
  dans la même transaction que son `ADD VALUE` ; `hold_status` et
  `lifecycle_event_type` sont tous deux concernés.
- **Ne pas réutiliser `expired`** : c'est le choix rejeté (Décisions), et
  l'expiration des réservations `pending` est une règle définie, à brancher un
  jour, qui ne doit pas se confondre avec celle-ci.
- **`lifecycle_event` est en ajout seul** : les tests d'intégration qui créent
  réservations et pertes doivent annuler leurs écritures.
- **Le refus et l'annulation partagent une définition** (« copie non supprimée,
  pas `lost` »). Deux écritures divergentes de cette règle feraient qu'une
  bibliothèque où une réservation est annulée l'accepte à nouveau, ou
  l'inverse.
- **Le menu calcule « Hold a book » à partir des copies que la table connaît** :
  pour le bibliothécaire, la liste contient les copies perdues (US-01) ; ne pas
  confondre « aucune copie `available` » (règle actuelle, qui reste) et « aucune
  copie restante » (nouvelle) — les deux masquent l'entrée.
