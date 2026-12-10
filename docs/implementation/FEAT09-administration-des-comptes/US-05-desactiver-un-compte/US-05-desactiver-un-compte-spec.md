# US-05 — Désactiver et réactiver un compte

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Administration des comptes |
| **Statut** | approved — 2026-12-10 |
| **Nature** | feature |
| **Dépend de** | US-01 (vue « Users », filtre de statut) ; [FEAT10 US-01](../../FEAT10-perte-d-un-emprunt/US-01-marquer-un-emprunt-perdu/US-01-marquer-un-emprunt-perdu-spec.md) (marquer un emprunt comme perdu, auquel renvoie le refus) |
| **Bloque** | — |
| **Portée** | back + front |
| **Casse l'existant ?** | Oui, à la marge : `POST /borrowings` et `POST /holds` refusent désormais un compte désactivé, qu'ils acceptaient. Le comptoir ne le proposait déjà pas. La règle « désactiver n'annule pas les emprunts en cours » ([règles accès §6](../../../business-rules/REGLES-METIER-ACCES.md)) est remplacée. |

---

## Story

**En tant qu'** administrateur
**je veux** désactiver le compte d'un élève qui part ou d'un membre du personnel
qui quitte l'école, une fois ses livres rendus ou déclarés perdus, et le
réactiver s'il revient
**afin que** la personne ne puisse plus se connecter ni emprunter, ne bloque
plus la file d'attente d'un livre, et ne parte pas avec des livres que
personne ne réclamera plus, sans que son historique disparaisse.

---

## Contexte

### La désactivation existe en base, et à moitié dans le code

```java
// server/src/main/java/net/booksnap/domain/auth/service/UserDetailsServiceImpl.java
// is_active is nullable in the database, hence Boolean rather than boolean.
if (!Boolean.TRUE.equals(user.getIsActive())) {
    log.info("Login rejected: account {} is inactive", user.getId());
    throw new UsernameNotFoundException(REJECTION_MESSAGE);
}
```

`searchActiveUsers` (`UserRepository`) ne propose que les comptes actifs aux
modales de prêt et de réservation. En revanche `BorrowingServiceImpl.createBorrowing`
(ligne 68) et `HoldServiceImpl.createHold` (ligne 63) chargent le compte par
`userRepository.findById` sans regarder `is_active` : par l'API, un compte
désactivé peut encore emprunter et réserver. Rien ne ferme les sessions d'un
compte désactivé : `is_active` n'est lu qu'à la connexion.

### Expirer une réservation `active` existe déjà

```java
// server/src/main/java/net/booksnap/domain/hold/service/HoldServiceImpl.java:166
@Transactional
public boolean expireHold(Long holdId) {
    Hold hold = holdRepository.findById(holdId)
            .filter(h -> h.getStatus() == Status.active)
            .orElse(null);
    …
    hold.setStatus(Status.expired);
    holdRepository.saveAndFlush(hold);

    Copy copy = hold.getCopy();
    entityManager.refresh(copy);
    promoteNextPendingHold(copy);
    return true;
}
```

Il ne traite que les réservations `active` (une réservation `pending` n'a pas de
copie). `HoldExpirationScheduler` l'appelle chaque nuit pour les copies non
retirées. `copy.status` suit les réservations par des triggers
(`.claude/CLAUDE.md`, « Copy status is owned by database triggers »).

### Les emprunts en cours d'un compte

Un emprunt en cours a le statut `borrowed` ou `overdue` (`borrowing.status`).
Il se termine aujourd'hui par un retour au comptoir
(`POST /borrowings/{id}/return`) ; FEAT10 US-01 ajoute la perte (« Mark as
lost » dans la vue « Loans »), pour un livre qui ne reviendra pas.

[Règles accès §6](../../../business-rules/REGLES-METIER-ACCES.md) dit
aujourd'hui l'inverse de cette story :

> Désactiver un compte **n'annule pas** ses emprunts en cours : les livres
> restent dus et doivent être rendus au comptoir.

Une fois le compte désactivé, il n'est plus proposé au comptoir : rien ne
rappelle plus à personne qu'un livre est encore chez lui.

Règles : [règles accès §6](../../../business-rules/REGLES-METIER-ACCES.md),
[décisions de la feature](../README.md#décisions-valables-pour-toute-la-feature),
[cycle de vie des réservations](../../../../.claude/CLAUDE.md).

---

## Décisions et non-objectifs

- **Désactiver est refusé tant que le compte a un emprunt en cours** (`borrowed`
  ou `overdue`), quel que soit son rôle. Chaque livre doit d'abord être rendu,
  ou son emprunt marqué comme perdu (FEAT10 US-01). Décidé avec l'utilisateur,
  à la place de la version précédente de cette story, où désactiver laissait
  les emprunts courir : un élève parti avec un livre deviendrait introuvable au
  comptoir, et le livre ne serait plus réclamé.
- **La modale explique le refus et liste les emprunts en cours** (titre, code
  de la copie, échéance, retard), avec un seul bouton « Close ».
  L'administrateur sait quels livres réclamer. Rejetés : n'afficher que leur
  nombre ; griser « Deactivate » dans le menu. La modale ne propose pas de
  marquer un emprunt comme perdu : ce geste est dans « Loans », ce qui garde
  les deux stories indépendantes.
- **Un refus `409` après une confirmation sans emprunt** (un prêt enregistré
  entre l'ouverture de la modale et le clic) recharge l'aperçu et bascule la
  modale sur la vue de refus, avec la raison donnée par le serveur et la liste
  à jour. **Si l'aperçu ne se charge pas**, la modale affiche « The account
  could not be deactivated. » avec le seul bouton « Cancel ». Décidé avec
  l'utilisateur à la relecture du plan, 2026-12-10.
- **Désactiver ferme toutes les sessions du compte, immédiatement** (décision de
  la feature).
- **Désactiver expire les réservations `pending` et `active` du compte.** Une
  copie mise de côté est libérée comme à une expiration normale : elle sert la
  réservation `pending` la plus ancienne pour ce livre dans cette bibliothèque,
  ou redevient `available`. Rejetés : conserver les réservations (un élève parti
  se verrait mettre une copie de côté, au détriment du suivant pendant toute la
  fenêtre de retrait) ; refuser la désactivation tant qu'une réservation est en
  cours (aucun moyen d'annuler une réservation n'existe).
- **La confirmation annonce le nombre de réservations qui vont expirer**, pour
  que l'administrateur sache ce qu'il déclenche.
- **Réactiver rend la connexion (s'il y a un mot de passe) et la recherche du
  comptoir, mais pas les réservations** : elles restent `expired`.
- **Un compte désactivé ne peut ni emprunter ni réserver, même par l'API.**
  Décidé avec l'utilisateur. Le comptoir ne le propose déjà pas. Sans ce
  contrôle, une réservation posée par l'API recréerait le blocage de file que
  la désactivation supprime, et un prêt recréerait l'emprunt en cours qu'elle
  interdit.
- **Un administrateur ne désactive jamais son propre compte** (décision de la
  feature).
- **Désactiver un compte déjà désactivé, ou réactiver un compte actif, ne change
  rien** et répond comme un succès.

**Hors périmètre de cette story** : marquer un emprunt comme perdu (FEAT10
US-01) ; la suspension datée (`suspended_until`, phase 6) ; l'annulation d'une
réservation par le personnel (backlog) ; la notification d'une réservation
expirée (backlog notifications).

---

## Scénarios

### Scenario: la confirmation annonce ce que la désactivation déclenche

```gherkin
Given l'élève "Clara Dupont" sans emprunt en cours, avec une réservation "pending" et une réservation "active"
And un administrateur sur "Users"
When il choisit "Deactivate" dans le menu de la ligne de Clara Dupont
Then une modale "Deactivate account" affiche "Clara Dupont will be signed out and will no longer be able to sign in."
And "Holds that will expire: 2."
And elle propose "Cancel" et "Deactivate"
```

### Scenario: un compte qui a des emprunts en cours ne peut pas être désactivé

```gherkin
Given l'élève "Clara Dupont" avec un emprunt en cours de "The Hobbit" (copie "PS-0042") et un emprunt en retard de "Matilda" (copie "PS-0107")
And un administrateur sur "Users"
When il choisit "Deactivate" dans le menu de la ligne de Clara Dupont
Then la modale "Deactivate account" affiche "Clara Dupont cannot be deactivated while this account has loans in progress. Each book must be returned, or its loan marked as lost, first."
And elle liste "The Hobbit" avec "PS-0042" et sa date d'échéance, et "Matilda" avec "PS-0107", sa date d'échéance et "Late"
And elle ne propose que "Close"
And Clara Dupont est toujours "Active"
```

### Scenario: l'API refuse de désactiver un compte qui a un emprunt en cours

```gherkin
Given le compte de Clara Dupont avec un emprunt <statut>
When un administrateur le désactive par l'API
Then la réponse est 409 avec le message "This account has loans in progress."
And le compte est toujours actif
And ses réservations n'ont pas changé

Examples:
  | statut    |
  | borrowed  |
  | overdue   |
```

### Scenario: un emprunt clos ne bloque plus la désactivation

```gherkin
Given le compte de Clara Dupont dont le seul emprunt a été <clos>
When un administrateur le désactive
Then le compte est désactivé

Examples:
  | clos                  |
  | rendu                 |
  | marqué comme perdu    |
```

### Scenario: l'administrateur désactive un élève

```gherkin
Given un administrateur dans "Deactivate account" de Clara Dupont, sans emprunt en cours
When il clique sur "Deactivate"
Then Clara Dupont disparaît de la liste filtrée sur "Active"
And elle apparaît avec "Deactivated" quand le filtre "Status" vaut "Deactivated"
```

### Scenario: un compte désactivé ne peut plus se connecter

```gherkin
Given le compte de Clara Dupont, qui a un mot de passe, désactivé
When elle se connecte avec son email et son mot de passe
Then l'écran de connexion affiche "Email or password is incorrect."
```

### Scenario: une session ouverte est fermée à la désactivation

```gherkin
Given le bibliothécaire Bob Johnson, sans emprunt en cours, connecté dans un autre navigateur
When un administrateur désactive son compte
Then à sa prochaine action, Bob arrive sur l'écran de connexion qui affiche "Your session has expired. Sign in again to carry on where you left off."
And sa session précédente reçoit 401 sur toute requête
```

### Scenario: un compte désactivé n'est plus proposé au comptoir

```gherkin
Given le compte de Clara Dupont désactivé
When un bibliothécaire cherche "Dupont" dans la modale de prêt
Then "Clara Dupont" n'est pas proposée
And elle n'est pas proposée non plus dans la modale de réservation
```

### Scenario: l'API refuse un prêt ou une réservation pour un compte désactivé

```gherkin
Given le compte de Clara Dupont désactivé
When un bibliothécaire crée par l'API <geste> pour Clara Dupont
Then la réponse est 409 avec le message "This account is deactivated."
And rien n'est créé

Examples:
  | geste                                   |
  | un prêt d'une copie disponible          |
  | une réservation d'un livre sans copie libre |
```

### Scenario: une réservation en attente expire à la désactivation

```gherkin
Given une réservation "pending" de Clara Dupont, sans emprunt en cours
When un administrateur désactive son compte
Then cette réservation est "expired"
And la réservation suivante de la file pour ce livre et cette bibliothèque devient la première
```

### Scenario: une copie mise de côté passe au suivant de la file

```gherkin
Given une réservation "active" de Clara Dupont sur une copie de Preschool, sans emprunt en cours
And une réservation "pending" de Daniel Smith pour le même livre à Preschool
When un administrateur désactive le compte de Clara Dupont
Then la réservation de Clara Dupont est "expired"
And la réservation de Daniel Smith est "active" sur cette copie
And la copie est "on_hold"
```

### Scenario: une copie mise de côté sans suivant redevient disponible

```gherkin
Given une réservation "active" de Clara Dupont sur une copie, sans emprunt en cours, et personne d'autre en file pour ce livre dans cette bibliothèque
When un administrateur désactive le compte de Clara Dupont
Then la copie est "available"
```

### Scenario: réactiver un compte

```gherkin
Given le compte de Clara Dupont désactivé, qui a un mot de passe
And un administrateur sur "Users", filtre "Status" à "Deactivated"
When il choisit "Reactivate" dans le menu de la ligne de Clara Dupont
Then une modale "Reactivate account" affiche "Clara Dupont will be able to sign in again. Expired holds are not restored."
When il clique sur "Reactivate"
Then Clara Dupont apparaît avec "Active" quand le filtre "Status" vaut "Active"
And elle se connecte avec son mot de passe
And elle est de nouveau proposée dans la modale de prêt
```

### Scenario: les réservations ne reviennent pas à la réactivation

```gherkin
Given une réservation de Clara Dupont expirée par la désactivation de son compte
When un administrateur réactive son compte
Then cette réservation est toujours "expired"
```

### Scenario: le menu propose l'action qui correspond au statut

```gherkin
Given un administrateur sur "Users", filtre "Status" à "All statuses"
Then le menu de la ligne d'un compte actif propose "Deactivate" et pas "Reactivate"
And le menu de la ligne d'un compte désactivé propose "Reactivate" et pas "Deactivate"
```

### Scenario: abandonner la désactivation

```gherkin
Given un administrateur dans "Deactivate account" de Clara Dupont, sans emprunt en cours
When il clique sur "Cancel"
Then Clara Dupont est toujours "Active"
And ses réservations n'ont pas changé
```

### Scenario: l'administrateur ne peut pas se désactiver lui-même

```gherkin
Given l'administrateur Alice Martin sur "Users"
Then le menu de sa propre ligne ne propose pas "Deactivate"
When il désactive son propre compte par l'API
Then la réponse est 403 avec le message "You cannot deactivate your own account."
And son compte est toujours actif
```

### Scenario: répéter le geste ne change rien

```gherkin
Given le compte de Clara Dupont déjà désactivé
When un administrateur le désactive de nouveau par l'API
Then la réponse est 200
And le compte est toujours désactivé
```

### Scenario: un compte inconnu

```gherkin
Given un administrateur connecté
When il désactive par l'API un compte qui n'existe pas
Then la réponse est 404
```

### Scenario: seul l'administrateur désactive ou réactive

```gherkin
Given un utilisateur connecté de rôle "<rôle>"
When il <geste> par l'API le compte de Clara Dupont
Then la réponse est 403
And le statut du compte est inchangé

Examples:
  | rôle      | geste      |
  | LIBRARIAN | désactive  |
  | LIBRARIAN | réactive   |
  | USER      | désactive  |
```

---

## Critères d'acceptation

- [x] `POST /api/v1/users/{id}/deactivate` et `POST /api/v1/users/{id}/reactivate`
      → `200` avec le compte ; `403` (`ApiError`,
      `"You cannot deactivate your own account."`) pour sa propre
      désactivation ; `404` (`ApiError`) pour un compte inconnu ; `409`
      (`ApiError`, `"This account has loans in progress."`) pour la
      désactivation d'un compte qui a un emprunt `borrowed` ou `overdue` ;
      `ADMIN` seulement.
- [x] Une lecture renvoie, pour la confirmation, les emprunts en cours
      (`borrowed` ou `overdue`) d'un compte — titre, code de la copie, date
      d'échéance, retard — et le nombre de ses réservations `pending` ou
      `active` ; `ADMIN` seulement.
- [x] Le contrôle des emprunts en cours, le changement de statut et
      l'expiration des réservations sont dans une même transaction ; les
      sessions sont fermées après sa validation.
- [x] Une réservation `active` est expirée par le même chemin que
      `HoldServiceImpl.expireHold` (promotion de la suivante comprise), pas par
      une mise à jour en masse.
- [x] `POST /borrowings` et `POST /holds` répondent `409` (`ApiError`,
      `"This account is deactivated."`) pour un compte désactivé.
- [x] Les règles sont déclarées dans `SecurityConfig` et ajoutées à
      `ApiAuthorizationMatrixTest` comme `ADMIN_ONLY`.
- [x] Textes de l'interface : actions « Deactivate » et « Reactivate » ; modale
      « Deactivate account » avec « {Name} will be signed out and will no
      longer be able to sign in. », « Holds that will expire: {m}. », boutons
      « Deactivate » et « Cancel » ; modale « Deactivate account » d'un compte
      qui a des emprunts en cours avec « {Name} cannot be deactivated while
      this account has loans in progress. Each book must be returned, or its
      loan marked as lost, first. », une ligne par emprunt (titre, code de la
      copie, échéance au format des autres listes, « Late » pour un emprunt en
      retard), bouton « Close » ; modale « Reactivate account » avec « {Name}
      will be able to sign in again. Expired holds are not restored. », boutons
      « Reactivate » et « Cancel » ; en cas d'échec « The account could not be
      deactivated. » / « The account could not be reactivated. » {Name} comme
      dans US-04.
- [x] [Règles accès §6](../../../business-rules/REGLES-METIER-ACCES.md) décrit
      le refus de désactiver un compte qui a des emprunts en cours, et
      l'expiration de ses réservations, à la place de « Désactiver un compte
      n'annule pas ses emprunts en cours ».
- [x] Un `.bru` par endpoint dans `server/API/UserController/`.
- [x] Critères permanents :
  - [x] Chaque scénario a un test automatisé nommé `US-05: <titre du scénario>`
  - [x] Toute la suite passe (`./mvnw -q test` depuis `server/`), et
        `npm run test:e2e` dans `web/`
  - [x] `npm run lint` dans `web/` ne signale aucune nouvelle erreur
  - [x] Un nouvel endpoint a son `.bru` dans `server/API/<Controller>/`
  - [x] Aucune migration appliquée n'est modifiée
  - [x] Le backend démarre avec `ddl-auto=validate`
  - [x] Commentaires de code en anglais, réduits à ce que le code ne peut pas dire

---

## Vérification de bout en bout

**Préparation** : voir la
[feature](../README.md#préparation-commune-aux-vérifications). Base
`booksnap_e2e`, backend et `npm run dev`, FEAT10 US-01 livrée. Deux
navigateurs : Alice (admin) dans l'un, Bob (bibliothécaire) dans l'autre. Un
livre A avec une seule copie à Preschool, des livres B et C avec chacun une
copie disponible, et une copie disponible d'un autre livre.

1. Bob prête les copies des livres B et C à Clara Dupont. Bob prête la copie du
   livre A à Emma Wilson, puis réserve le livre A pour Clara, puis pour Daniel
   Smith. Bob enregistre le retour du livre A → la réservation de Clara passe
   « active » (onglet des réservations).
2. Alice, **Users** → menu de sa propre ligne : pas de « Deactivate ».
3. Alice, « Deactivate » sur Clara Dupont → « Clara Dupont cannot be
   deactivated… », les livres B et C listés → « Close » → Clara est toujours
   « Active ».
4. Bob, **Loans** → rendre le livre B ; « Mark as lost » sur le livre C.
5. Alice, « Deactivate » sur Clara → « Holds that will expire: 1. » →
   « Cancel » → rien n'a changé.
6. Alice, « Deactivate » sur Clara → « Deactivate » → Clara disparaît de la
   liste ; filtre « Deactivated » → Clara « Deactivated ».
7. Bob, onglet des réservations → la réservation de Clara est expirée, celle de
   Daniel est « active » sur la copie du livre A. Bob ouvre la modale de prêt
   d'une autre copie disponible et cherche « Dupont » → Clara n'est pas
   proposée.
8. Alice désactive Bob → dans le navigateur de Bob, cliquer → « Your session
   has expired… » ; se reconnecter → « Email or password is incorrect. »
9. Alice, filtre « Deactivated » → « Reactivate » sur Bob → « Bob Johnson will
   be able to sign in again… » → « Reactivate ». Bob se reconnecte → connecté.
10. Alice réactive Clara → la réservation expirée de Clara est toujours expirée.

**Nettoyage** : rien sur `booksnap_e2e`. Sur la base de développement, les
emprunts et réservations créés restent dans `lifecycle_event`.

---

## Points de vigilance

- **Ne pas expirer les réservations par un `UPDATE hold SET status = 'expired'`** :
  la promotion de la réservation suivante est dans le service, pas dans un
  trigger (`.claude/CLAUDE.md`, « Hold lifecycle »). Une mise à jour en masse
  libère la copie sans servir la file.
- **L'ordre des flushs décide du statut de la copie** : expirer une réservation
  `active`, relire la copie (`entityManager.refresh`), puis promouvoir — comme
  `expireHold`. Plusieurs réservations du même compte dans une transaction
  multiplient ce piège.
- **`expireHold` ignore les réservations `pending`** (`filter(h -> h.getStatus() == Status.active)`) :
  l'appeler sur une réservation en attente renvoie `false` sans rien faire.
- **Ne pas casser `HoldExpirationScheduler`**, qui appelle `expireHold` hors
  transaction englobante.
- **Le refus doit être vérifié côté serveur, au moment de désactiver**, pas
  seulement dans la modale : un prêt peut être enregistré au comptoir entre
  l'ouverture de la modale et le clic sur « Deactivate ».
- **« Emprunt en cours » veut dire `borrowed` ou `overdue`** : un emprunt rendu
  ou marqué comme perdu (FEAT10 US-01) ne bloque pas. Tester l'absence de
  `returned` compterait un emprunt perdu comme « en cours » et refuserait à
  tort la désactivation.
- **`is_active` est nullable** : un `NULL` compte comme désactivé (US-01), comme
  dans `UserDetailsServiceImpl`. La vérification ajoutée à `createBorrowing` /
  `createHold` doit suivre la même règle.
- **`lifecycle_event` est en ajout seul** : les tests d'intégration qui créent
  prêts et réservations doivent annuler leurs écritures.
