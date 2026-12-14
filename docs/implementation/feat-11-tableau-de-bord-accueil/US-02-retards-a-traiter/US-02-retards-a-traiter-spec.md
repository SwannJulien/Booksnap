# US-02 — Voir qui est en retard

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Tableau de bord de la page d'accueil |
| **Statut** | approved — 2026-12-14 (amendée) |
| **Nature** | feature |
| **Dépend de** | [US-01](../US-01-etat-des-lieux/US-01-etat-des-lieux-spec.md) (le tableau de bord, son sélecteur de bibliothèque) |
| **Bloque** | — |
| **Portée** | back + front |
| **Casse l'existant ?** | Non. Borrowings peut désormais s'ouvrir directement sur le filtre « Late » ; ouverte comme aujourd'hui, la page ne change pas. |

---

## Story

**En tant que** bibliothécaire ou administrateur
**je veux** voir sur l'accueil les emprunts en retard les plus anciens, avec
l'élève, le livre et le nombre de jours de retard
**afin de** savoir qui relancer en premier, sans chercher dans Borrowings.

---

## Contexte

### Les retards ne se voient aujourd'hui que dans Borrowings

La page Borrowings liste les emprunts en cours, paginés par 10 et triés par date
d'échéance :

```java
// server/src/main/java/net/booksnap/domain/borrowing/api/BorrowingController.java
public PagedResponse<BorrowingResponse> getBorrowings(
        @RequestParam(required = false) String q,
        @RequestParam(required = false) Status status,
        @PageableDefault(size = 10, sort = "endDate") Pageable pageable) {
    return borrowingService.getActiveBorrowings(q, status, pageable);
}
```

Elle n'a pas de filtre par bibliothèque. Son filtre « Late » est un état interne
de la vue, choisi en cliquant ; aucune adresse ne l'ouvre déjà filtrée :

```js
// web/src/views/borrowing-view/borrowing-view.js:32
// The two lists answer different questions, so each brings its own status filters
    { label: 'All Loans', status: '' },
    { label: 'Late', status: 'overdue' },
    { label: 'On-time', status: 'borrowed' },
...
    this._status = '';
```

La route est `/borrowings` (`web/src/booksnap-app.js:97`).

### Ce que l'on sait d'un emprunt en retard

| Donnée | Source |
|---|---|
| Élève | `borrowing.user_id` → `users.first_name`, `last_name`, `key_stage`, `house` |
| Livre | `borrowing.copy_id` → `copy.book_id` → `book.title` |
| Copie | `copy.identification_code` (pas unique : les fixtures ont trois copies `SCI-TYS`) |
| Échéance | `borrowing.end_date` |
| Retard | `borrowing.status = overdue`, posé chaque nuit par `OverdueBorrowingScheduler` |

La page Borrowings affiche déjà le retard en jours, depuis la date d'échéance :

```js
// web/src/utils/dateFormatter.js
/** Whole days between a past due date and today, floored at 1 ("Late (1 days)"). */
export function daysLate(endDateStr) { … }
/** `2023-10-12` -> `Oct 12, 2023` */
export function formatDate(dateStr) { … }
```

Les libellés des key stages existent déjà : `Pre-school`, `KS-1` … `KS-5`
(`web/src/features/user/account-options.js`, `KEY_STAGES`).

---

## Décisions et non-objectifs

- **Les 10 retards les plus anciens**, triés par date d'échéance, la plus
  ancienne d'abord, puis par nom et prénom de l'emprunteur. Rejetés : tous les
  retards paginés sur l'accueil (la liste complète existe déjà dans Borrowings),
  et 5 lignes comme sur la maquette.
- **Le titre donne le nombre total de retards**, pas le nombre de lignes
  affichées.
- **Un seul style pour tous les retards**, sans code couleur selon l'ancienneté :
  le tri suffit à lire la gravité, et un seuil serait une règle métier sans
  réglage. Rejeté : orange puis rouge au-delà d'un seuil (maquette A), et le
  regroupement par gravité (maquette B).
- **Le lien vers Borrowings ouvre la page avec le filtre « Late » actif.** Il
  porte sur toutes les bibliothèques, car Borrowings n'a pas de filtre par
  bibliothèque. C'est une **limite connue et acceptée** : ajouter ce filtre à
  Borrowings est hors périmètre.
- **Amendé le 2026-12-14 : le premier changement de filtre ou d'onglet retire le
  filtre de l'adresse.** Arrivée par le lien, Borrowings porte le filtre « Late »
  dans son adresse ; dès que l'utilisateur choisit un autre filtre ou passe d'un
  onglet à l'autre (« Borrowed », « On Hold »), l'adresse redevient celle de
  Borrowings sans filtre, sans ajouter d'étape à l'historique. Une adresse qui
  annonce « Late » sous « All Loans » ou « On Hold » serait trompeuse.
  Conséquence acceptée : après ce clic, un rechargement revient au filtre par
  défaut, comme aujourd'hui. Ouverte sans filtre dans l'adresse, Borrowings ne
  touche jamais à son adresse. Rejetés : garder `?status=overdue` après le clic
  (l'adresse contredit le filtre affiché), et refléter chaque filtre dans
  l'adresse (Borrowings ouverte depuis le menu changerait).
- **Les emprunts du personnel en retard figurent dans la liste** : ce sont des
  emprunts. La seconde ligne affiche le key stage et la house du compte quand il
  en a ; un emprunteur qui n'a ni l'un ni l'autre n'a pas de seconde ligne.
- **Le nombre de jours de retard** est la différence entre aujourd'hui et la date
  d'échéance, au moins 1, comme `daysLate` dans Borrowings.
- **Confirmé à la relecture (2026-12-13)** : la colonne « Days late » affiche le nombre seul
  (« 23 »), sans le mot « days ».

**Hors périmètre de cette story** : relancer l'élève (aucune notification) ;
agir sur l'emprunt depuis l'accueil (retour, perte), qui reste dans Borrowings ;
un filtre par bibliothèque dans Borrowings.

---

## Scénarios

### Scénario : les retards s'affichent du plus ancien au plus récent

```gherkin
Given aujourd'hui est le 2026-12-13
And Clara Dupont (KS-1, Picasso) a emprunté « The Hobbit », copie FAN-TOL, à échéance du 2026-11-20, en retard
And Daniel Smith (KS-4, Dali) a emprunté « Sapiens », copie HIS-HAR, à échéance du 2026-12-10, en retard
When Bob ouvre la page d'accueil
Then une section intitulée « Overdue loans (2) » affiche un tableau aux colonnes « Student », « Book », « Copy », « Due », « Days late »
And la première ligne est « Clara Dupont » / « KS-1 · Picasso », « The Hobbit », « FAN-TOL », « Nov 20, 2026 », « 23 »
And la seconde ligne est « Daniel Smith » / « KS-4 · Dali », « Sapiens », « HIS-HAR », « Dec 10, 2026 », « 3 »
```

### Scénario : à échéance égale, les retards sont triés par nom de l'emprunteur

```gherkin
Given Henry Anderson et Clara Dupont ont chacun un emprunt en retard, tous deux à échéance du 2026-12-01
When Bob ouvre la page d'accueil
Then la ligne de « Henry Anderson » précède celle de « Clara Dupont »
```

### Scénario : au-delà de 10 retards, seuls les 10 plus anciens s'affichent

```gherkin
Given 12 emprunts en retard, d'échéances toutes différentes
When Bob ouvre la page d'accueil
Then le titre de la section est « Overdue loans (12) »
And le tableau a 10 lignes
And les 2 emprunts aux échéances les plus récentes n'y figurent pas
```

### Scénario : un emprunt à l'heure ne figure pas parmi les retards

```gherkin
Given Clara a un emprunt borrowed, à échéance d'aujourd'hui
And elle n'a aucun emprunt en retard
When Bob ouvre la page d'accueil
Then la section des retards ne contient pas de ligne pour Clara
```

### Scénario : un emprunt rendu ou perdu ne figure pas parmi les retards

```gherkin
Given Clara a un emprunt returned et un emprunt lost, tous deux à échéance passée
When Bob ouvre la page d'accueil
Then la section des retards ne contient pas de ligne pour Clara
```

### Scénario : un emprunteur sans key stage ni house figure sans seconde ligne

```gherkin
Given Paul Durand, bibliothécaire sans key stage ni house, a un emprunt en retard
When Alice ouvre la page d'accueil
Then une ligne affiche « Paul Durand » sans seconde ligne sous le nom
```

### Scénario : sans retard, la section le dit

```gherkin
Given aucun emprunt en retard
When Bob ouvre la page d'accueil
Then la section affiche « No overdue loans. »
And elle n'affiche ni tableau ni lien vers Borrowings
```

### Scénario : le choix de bibliothèque filtre les retards

```gherkin
Given Clara a un emprunt en retard sur une copie de Preschool
And Daniel a un emprunt en retard sur une copie de Primary
When Bob choisit « Primary »
Then le titre de la section est « Overdue loans (1) »
And le tableau n'a qu'une ligne, celle de « Daniel Smith »
```

### Scénario : le lien ouvre Borrowings sur le filtre « Late »

```gherkin
Given au moins un emprunt en retard
When Bob clique sur « See all overdue loans in Borrowings »
Then la page Borrowings s'ouvre avec le filtre « Late » sélectionné
And elle ne liste que des emprunts en retard
```

### Scénario : le lien vers Borrowings ignore la bibliothèque choisie

```gherkin
Given Clara a un emprunt en retard à Preschool et Daniel un emprunt en retard à Primary
And Bob a choisi « Primary » sur l'accueil
When il clique sur « See all overdue loans in Borrowings »
Then Borrowings, filtrée sur « Late », liste les emprunts de Clara et de Daniel
```

### Scénario : choisir un autre filtre retire « Late » de l'adresse de Borrowings

```gherkin
Given Bob est sur la page d'accueil
And il a ouvert Borrowings par le lien « See all overdue loans in Borrowings »
When il choisit « All Loans »
Then l'adresse est celle de Borrowings sans filtre
When il revient en arrière
Then la page d'accueil s'affiche
When il rouvre Borrowings par le lien, choisit « All Loans » et recharge la page
Then le filtre « All Loans » est sélectionné
```

### Scénario : changer d'onglet retire « Late » de l'adresse de Borrowings

```gherkin
Given Bob a ouvert Borrowings par le lien « See all overdue loans in Borrowings »
When il choisit l'onglet « On Hold »
Then l'adresse est celle de Borrowings sans filtre
```

### Scénario : une adresse de Borrowings au filtre inconnu retombe sur « All Loans »

```gherkin
Given Bob est connecté
When il ouvre Borrowings par une adresse qui demande un filtre de statut inconnu
Then le filtre « All Loans » est sélectionné
And la page liste tous les emprunts en cours
```

### Scénario : Borrowings ouverte depuis le menu ne change pas

```gherkin
Given Bob est sur la page d'accueil
When il ouvre « Borrowings » depuis le menu
Then le filtre « All Loans » est sélectionné
When il choisit « Late »
Then l'adresse est celle de Borrowings sans filtre
```

---

## Critères d'acceptation

- [x] Chaque scénario a un test automatisé nommé `US-02: <titre du scénario en anglais>`
- [x] Les tests backend passent en entier (`./mvnw -q test` depuis `server/`), et
      les tests de bout en bout de cette story passent — les fichiers que nomme la
      carte des tests du plan (`npm run test:e2e -- <fichiers>` dans `web/`). La
      suite de bout en bout entière tourne une fois par feature, à `/pr`
- [x] `npm run lint` dans `web/` ne signale aucune nouvelle erreur
- [x] Un nouvel endpoint a son fichier `.bru` dans `server/API/<Controller>/` ; un
      endpoint dont le contrat change met à jour le sien
- [x] L'accès est réservé à `LIBRARIAN` et `ADMIN`, déclaré dans `SecurityConfig`
      et couvert par `ApiAuthorizationMatrixTest`
- [x] L'ouverture de Borrowings filtrée sur « Late » passe par l'adresse de la
      page (un lien, qu'un rechargement conserve), pas par un état partagé en
      mémoire
- [x] La date et le nombre de jours de retard sont formatés par les utilitaires
      existants de `web/src/utils/dateFormatter.js`, et le key stage par les
      libellés de `KEY_STAGES`
- [x] Les commentaires du code sont en anglais et limités à ce que le code ne dit
      pas (`.claude/CLAUDE.md`)

---

## Vérification de bout en bout

**Préparation** : voir la [préparation commune](../README.md#préparation-commune-aux-vérifications).
Sur `booksnap_e2e`. La bibliothèque `Primary` existe mais n'a aucune copie :
y ajouter une copie de « Sapiens » depuis le catalogue.

1. Se connecter comme Bob. Prêter à Clara une copie de « The Hobbit » (Preschool),
   et à Daniel Smith la copie de « Sapiens » de Primary → l'accueil affiche
   « No overdue loans. ».
2. Dans le shell de la base, reculer l'échéance de l'emprunt de Clara à 23 jours
   avant aujourd'hui et celle de Daniel à 3 jours avant aujourd'hui, puis
   redémarrer le backend. Recharger l'accueil → « Overdue loans (2) » ; Clara en
   premier avec « KS-1 · Picasso » et « 23 », puis Daniel avec « 3 ».
3. Choisir « Primary » → « Overdue loans (1) », seule la ligne de Daniel reste.
4. Cliquer sur « See all overdue loans in Borrowings » → Borrowings s'ouvre avec
   « Late » sélectionné, et liste Clara et Daniel.
5. Recharger cette page → le filtre « Late » est toujours sélectionné.
6. Choisir « All Loans » → l'adresse redevient `/borrowings`, sans filtre. Revenir
   en arrière → la page d'accueil s'affiche, pas Borrowings filtrée.
7. Rouvrir Borrowings par le lien, puis passer à l'onglet « On Hold » →
   l'adresse redevient `/borrowings`.
8. Revenir à l'accueil, puis ouvrir « Borrowings » depuis le menu → « All Loans » est sélectionné ; choisir
   « Late » → l'adresse reste `/borrowings`.

**Nettoyage** : rien ; `booksnap_e2e` est reconstruite à chaque exécution.

---

## Points de vigilance

- **Le retard se lit dans `borrowing.status`**, pas dans `end_date < today` : la
  carte « Overdue » (US-01), cette liste et le filtre « Late » doivent compter la
  même chose. Le nombre de jours, lui, se calcule depuis `end_date`.
- **Le tri par défaut de Borrowings (`sort = "endDate"`) n'a pas de critère
  secondaire.** L'accueil en exige un (le nom de l'emprunteur), sans quoi deux
  retards de même échéance changent d'ordre d'un chargement à l'autre et le test
  devient instable.
- **Ne pas confondre le nombre total et le nombre de lignes** : le titre compte
  tous les retards de la bibliothèque choisie, même au-delà de 10.
