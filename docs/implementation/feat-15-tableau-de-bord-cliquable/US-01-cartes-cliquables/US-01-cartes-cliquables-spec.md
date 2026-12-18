# US-01 — Chaque carte du tableau de bord ouvre la liste qu'elle compte

[← Feature](../README.md)

| | |
|---|---|
| **Feature** | Tableau de bord cliquable |
| **Status** | approved — 2026-12-18 |
| **Kind** | feature |
| **Depends on** | — |
| **Blocks** | — |
| **Scope** | front |
| **Breaks existing behavior?** | Non — `/borrowings?status=overdue` garde son sens ; l'onglet "On Hold" devient atteignable par l'adresse |

---

## Story

**As a** bibliothécaire ou administrateur
**I want** ouvrir, d'un clic sur une carte du tableau de bord, la liste que cette carte compte
**so that** je n'aie pas à aller sur Catalog ou Borrowings et y refaire le filtre à la main pour voir qui se cache derrière un chiffre

## Context

Les cinq cartes sont des `section` inertes :

```js
// web/src/features/dashboard/counter-cards-bks/counter-cards-bks.js
const CARDS = [
  { id: 'copies', title: 'Copies', key: 'ownedCopies' },
  { id: 'on-loan', title: 'On loan now', key: 'loansInProgress' },
  { id: 'overdue', title: 'Overdue', key: 'overdueLoans', alertAbove: 0 },
  { id: 'holds-queue', title: 'Holds in queue', key: 'holdsInQueue' },
  { id: 'ready-pickup', title: 'Ready for pickup', key: 'holdsReadyForPickup' },
];
…
<section class="counter-card" aria-labelledby="${id}-title">
```

Borrowings lit déjà `?status=` à l'arrivée, mais seulement pour l'onglet "Borrowed" (feat-11) :

```js
// web/src/views/borrowing-view/borrowing-view.js
onBeforeEnter(location) {
  const requested = location.searchParams.get('status');
  const isKnown = QUICK_FILTERS[BORROWED].some(f => f.status === requested);
  this._mode = BORROWED;
  this._status = isKnown ? requested : '';
  this.page = 1;
}
```

| Carte | Ce qu'elle compte (`DashboardServiceImpl.getCounters`) | Filtre équivalent dans l'app |
|---|---|---|
| Copies | exemplaires possédés, non supprimés | Catalog (`/catalog`) |
| On loan now | prêts en cours (`borrowed` + `overdue`) | Borrowings › Borrowed › "All Loans" |
| Overdue | prêts en retard (`overdue`) | Borrowings › Borrowed › "Late" |
| Holds in queue | holds `pending` | Borrowings › On Hold › "Waiting" |
| Ready for pickup | holds `active` | Borrowings › On Hold › "Ready" |

Le compteur filtre par bibliothèque (sélecteur "Library") ; ni Catalog ni Borrowings n'ont de filtre par bibliothèque.

Règles en jeu : `.claude/CLAUDE.md` — « Vaadin Router reuses a view's element… » (`onBeforeEnter` n'agit que sur une vue nouvellement créée).

---

## Decisions and non-goals

- **La carte ouvre la liste de toutes les bibliothèques, quelle que soit la bibliothèque choisie** — Borrowings et Catalog n'ont pas de filtre par bibliothèque ; en ajouter un changerait les endpoints de liste et sortirait de cette story. Choisi par l'utilisateur le 2026-12-18 : le chiffre de la carte peut donc différer du total de la liste quand une bibliothèque est choisie.
- **Toute la carte est cliquable, et le lien porte le titre de la carte comme nom** ("Overdue", "Holds in queue"…) — la carte reste une région nommée par son titre ; rejeté : un lien "See all" sous chaque chiffre, qui ajoute cinq textes pour une seule action.
- **La carte reste cliquable quand son chiffre vaut 0** — la liste vide dit déjà "No borrowings found" / "No holds found".
- **Les holds sont adressés par `?tab=holds&status=…`** — même mécanisme que `?status=overdue` de feat-11, étendu à l'onglet "On Hold" ; l'adresse est nettoyée de la même façon dès qu'on change de filtre ou d'onglet.
- **2026-12-18, après la vérification — la liste des retards perd son total dans le titre** : il se lit simplement "Overdue loans". Selon l'utilisateur : « On le voit déjà très bien dans la carte qui est tout en haut. » Le total reste sur la carte "Overdue". Revient sur une règle de feat-11.
- **Assumed, not confirmed** : "On loan now" ouvre `/borrowings` sans paramètre (onglet Borrowed, "All Loans"), puisque c'est déjà le filtre par défaut.

**Out of scope for this story** : un filtre par bibliothèque dans Borrowings ou Catalog.

---

## Scenarios

### Scenario: the Copies card opens the catalogue

```gherkin
Given a librarian on the home page
When they click the "Copies" card
Then the Catalog page is shown
```

### Scenario: the loan cards open Borrowings on the matching loan filter

```gherkin
Given a librarian on the home page, with one loan on time and one overdue loan
When they click the "On loan now" card
Then Borrowings shows the "Borrowed" tab with "All Loans" pressed, listing both loans
When they go back and click the "Overdue" card
Then Borrowings shows the "Borrowed" tab with "Late" pressed, listing only the overdue loan
```

### Scenario: the hold cards open the On Hold tab on the matching filter

```gherkin
Given a librarian on the home page, with one waiting hold and one hold ready for pickup
When they click the "Holds in queue" card
Then Borrowings shows the "On Hold" tab with "Waiting" pressed, listing only the waiting hold
When they go back and click the "Ready for pickup" card
Then Borrowings shows the "On Hold" tab with "Ready" pressed, listing only the hold ready for pickup
```

### Scenario: a card opens its list for every library, whichever library is selected

```gherkin
Given an overdue loan in library A and another in library B
And a librarian on the home page with library A selected, the "Overdue" card showing 1
When they click the "Overdue" card
Then Borrowings lists both overdue loans
```

---

## Acceptance criteria

- [x] Adresses : Copies → `/catalog` ; On loan now → `/borrowings` ; Overdue → `/borrowings?status=overdue` ; Holds in queue → `/borrowings?tab=holds&status=pending` ; Ready for pickup → `/borrowings?tab=holds&status=active`
- [x] Une valeur inconnue de `tab` ou de `status` ouvre Borrowings sur l'onglet "Borrowed", "All Loans" — comme aujourd'hui pour `status`
- [x] Chaque carte reste une région nommée par son titre (les tests feat-11 de `dashboard.spec.js` la trouvent ainsi) et contient un lien du même nom
- [x] Les tests feat-11 existants de `dashboard.spec.js` et `borrowing-view.spec.js` passent ; seuls ceux qui lisent le total dans le titre de la liste des retards sont réécrits pour le lire sur la carte "Overdue"
- [x] Le titre de la liste des retards se lit "Overdue loans", sans nombre
- [x] Every scenario has an automated test named `feat-15: <scenario title>`
- [x] The whole test suite passes (`./mvnw -q test` from `server/`)
- [x] If the test map names end-to-end tests: their files pass (`npm run test:e2e -- <files>` in `web/`) — the whole end-to-end suite runs at `/pr`
- [x] If `web/` changed: `npm run lint` in `web/` reports no new error
- [x] A new endpoint has a `.bru` file in `server/API/<Controller>/`; a changed contract updates the existing one
- [x] A schema change is a new `V<n>__….sql`; no applied migration is edited
- [x] The backend starts with `ddl-auto=validate` passing
- [x] Comments in code are in English and kept to what the code cannot say (`.claude/CLAUDE.md`, "Comments are the exception")

---

## End-to-end verification

**Setup** : `server/scripts/reset-dev-db.sh --yes` (jeu de démo : prêts en cours, en retard, holds en attente et prêts à retirer), backend `:8080`, `npm run dev` dans `web/`, connexion `librarian@example.com` / `booksnap-librarian`.

1. Accueil, "All libraries" → cliquer la carte "Copies" → la page Catalog.
2. Retour, cliquer "On loan now" → Borrowings, onglet "Borrowed", "All Loans" enfoncé ; le total en bas égale le chiffre de la carte.
3. Retour, cliquer "Overdue" → "Late" enfoncé ; total égal au chiffre de la carte.
4. Retour, cliquer "Holds in queue" → onglet "On Hold", "Waiting" enfoncé ; total égal au chiffre.
5. Retour, cliquer "Ready for pickup" → "On Hold", "Ready" enfoncé ; total égal au chiffre.
6. Retour, choisir "Preschool", cliquer "Overdue" → la liste montre les prêts en retard de toutes les bibliothèques (total ≥ chiffre de la carte).
7. Sur Borrowings ouvert depuis "Holds in queue", cliquer "All Holds" → l'adresse redevient `/borrowings`, la liste reste sur l'onglet "On Hold".

**Cleanup** : aucun — rien n'est écrit.

---

## Watch out for

- **Ne lis pas l'onglet dans `connectedCallback` ou le constructeur seulement** — si un jour Borrowings est déjà à l'écran, le router réutilise l'élément ; ici on vient toujours de l'accueil, donc `onBeforeEnter` suffit, comme pour feat-11, mais ne déplace pas la lecture ailleurs.
- **N'envoie pas `?status=pending` sans `tab=holds`** — `pending` n'est pas un filtre de l'onglet Borrowed : la vue l'ignorerait et ouvrirait "All Loans", avec des chiffres qui semblent plausibles.
- **Ne fais pas de la `section` un `<a>`** — elle perdrait son rôle de région, et les tests feat-11 qui trouvent les cartes par `getByRole('region', { name })` tomberaient.
- **Totaux sur `booksnap_e2e`** — d'autres specs y créent prêts et holds : le test du scénario 4 travaille sur deux bibliothèques qu'il crée (sans "Preschool" ni "Primary" dans le nom) et vérifie la présence des lignes, pas un total absolu.
