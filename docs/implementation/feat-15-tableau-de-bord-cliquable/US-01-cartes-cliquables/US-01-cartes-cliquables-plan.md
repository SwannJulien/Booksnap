# US-01 — Implementation plan

[← Spec](US-01-cartes-cliquables-spec.md) · [← Feature](../README.md)

> Disposable. The spec is the durable document; this plan is a route through the
> code as it stood on 2026-12-18 and may be deleted once the story ships.

## State of play

- `counter-cards-bks` renders five inert `<section class="counter-card" aria-labelledby="<id>-title">` from the `CARDS` table; no link.
- `borrowing-view.onBeforeEnter` already turns `?status=overdue` (or `borrowed`) into the "Borrowed" tab with that filter pressed, and `_dropAddressFilter` clears the query string on any filter or tab change (feat-11). It always forces `_mode = BORROWED`: `?status=pending` is ignored today.
- The hold filters exist: `QUICK_FILTERS[HOLD]` — "Ready" = `active`, "Waiting" = `pending`.
- `/catalog` and `/borrowings` are protected routes in `web/src/booksnap-app.js`; the router intercepts plain `<a href>` clicks.

---

## Design choices

None.

---

## Test map

| Scenario | Level | Test file | Drives | Setup |
|---|---|---|---|---|
| the Copies card opens the catalogue | end-to-end | `web/test/e2e/dashboard.spec.js` | `/` as the librarian; `getByRole('region', { name: 'Copies', exact: true }).getByRole('link', { name: 'Copies' })`, click → URL `/catalog`, heading level 1 "Library Catalog" | `signIn(page, ACCOUNTS.librarian)` from `support/sign-in.js` |
| the loan cards open Borrowings on the matching loan filter | end-to-end | `web/test/e2e/dashboard.spec.js` | the "On loan now" then "Overdue" card links (same locator shape, link named as the card) → URL `/borrowings` then `/borrowings?status=overdue`; tab "Borrowed" (`role=tab`, `aria-selected=true`); chip "All Loans" / "Late" (`getByRole('button', { name, exact: true, pressed: true })`); rows in the list | a student made with `createStudent()` (unique name), one `insertBorrowing(insertCopy(createLibrary('Clickable …')), 'borrowed', { userId })` and one `'overdue'` with `startDate: 'current_date - 20', endDate: 'current_date - 6'`, from `support/dashboard-fixtures.js`. The list is paginated (10) on a shared database: type the student's name (≥ 3 characters) in the "Search by name, email, or user ID..." box after landing, then check which book rows are listed — that the overdue loan is present and the on-time loan absent under "Late", both present under "All Loans". The search keeps the pressed chip |
| the hold cards open the On Hold tab on the matching filter | end-to-end | `web/test/e2e/dashboard.spec.js` | the "Holds in queue" then "Ready for pickup" card links → URL `/borrowings?tab=holds&status=pending` then `/borrowings?tab=holds&status=active`; tab "On Hold" selected; chip "Waiting" / "Ready" pressed | `insertHold(library, 'pending', …)` and `insertHold(library, 'active', { copyId })` from `support/dashboard-fixtures.js` — read its signature: it places the hold for a user; distinguish the two rows by book title or by a dedicated student and the search box, as above |
| a card opens its list for every library, whichever library is selected | end-to-end | `web/test/e2e/dashboard.spec.js` | select library A in the "Library" selector (`getByLabel('Library', { exact: true })`), "Overdue" counter (`.counter-value` in the region) reads 1, click the "Overdue" card link → both overdue loans listed | two libraries made with `createLibrary` (names without "Preschool" or "Primary"), one overdue loan in each for a dedicated student (`createStudent()`), search by that student's name |

### Existing tests this story changes

None. The feat-11 tests in `dashboard.spec.js` and `borrowing-view.spec.js` must keep passing unchanged.

### Not automated

None.

---

## Steps

### 1. Borrowings reads the tab from the address

`web/src/views/borrowing-view/borrowing-view.js`, `onBeforeEnter`: read `tab`; `'holds'` → `HOLD`, anything else → `BORROWED`; then validate `status` against `QUICK_FILTERS[mode]` (unknown → `''`). Keep the `page = 1`. `_dropAddressFilter` already clears the whole query string, so `tab` leaves with `status` — nothing to change there.

Update the comment above `onBeforeEnter` only if it stops being true (it still is).

### 2. Each card holds a link named by its title

`web/src/features/dashboard/counter-cards-bks/counter-cards-bks.js`: add an `href` to each `CARDS` entry (addresses in the spec's first criterion). Keep the `section` and its `aria-labelledby`; put the title inside an `<a href=…>` within the `h2`, and stretch the link over the card with `::after { position: absolute; inset: 0 }` on a `position: relative` card, so the whole card is clickable while the region and its accessible name stay.

The link's accessible name must be the title alone: the arrow icon is `aria-hidden`.

### 3. Visual refresh (approved prototypes, no behavior)

Per the canvas https://claude.ai/artifact/3SX4LHwsi1oVVjbUuD8yst:

- `counter-cards-bks-styles.js`: per-card tint via a class from `CARDS` (`tone-loan` green, `tone-overdue` red, `tone-queue` blue, `tone-ready` amber, Copies neutral): coloured border, title and value; the overdue card gets full red border and tint only when `is-alert`. Hover lift and arrow, disabled under `prefers-reduced-motion`. Two columns with Copies full width below the mobile breakpoint.
- `web/src/styles.css`: add the colours as tokens (`--clr-info` blue, `--clr-ready` amber already used raw as `#f59e0b` in `borrowing-view-styles.js`, `--clr-text-soft` for muted text on cards, which passes 4.5:1 on `--clr-card-gray`).
- `overdue-loans-bks`: title in light text with a count pill, red-tinted border; days late as a red pill; below the breakpoint, rows become stacked items (the table is kept for desktop; switch with CSS only, keeping the `table` element so `overdueRows` in `dashboard.spec.js` — `tbody tr` — still finds rows: display the table as blocks under the breakpoint).
- `book-statistics-bks`, `reader-statistics-bks`: section titles light, with a tinted icon tile (most green, least amber, top readers blue); top-readers bar blue; grid `minmax(min(24rem, 100%), 1fr)` so nothing overflows a phone.
- `home-view-styles.js`: library filter stacks under the breakpoint; period options become a 2×2 grid; `h2` light.

The `h2` texts in the components must not change: the e2e tests find regions by them ("Overdue loans (N)", "Most borrowed", …).

---

## Acceptance criteria trace

| Spec criterion | Step |
|---|---|
| Adresses | 1, 2 |
| `tab`/`status` inconnus → Borrowed, All Loans | 1 |
| Région + lien du même nom | 2 |
| Tests feat-11 inchangés | 2, 3 |
| Scenario tests named `feat-15: …` | test-writer |
| Back suite, `.bru`, migration, ddl-auto | none needed: no back change; back suite run whole |
| Lint | 1–3 |
| Comments | 1–3 |

---

## Where this is likely to break

- **The stretched link and the card's own `section` role**: making the `section` an `<a>` drops the region role and breaks every `card(page, title)` locator in `dashboard.spec.js` — symptom: dozens of feat-11 timeouts.
- **`?tab=holds&status=pending` on a reused element**: not reachable from home (always a new element), but a test that navigates `/borrowings` → `/` → card works only because home replaces the view; don't move the read into `updated`.
- **Shared `booksnap_e2e`**: lists are paginated by 10; without the search box the rows a test created may sit on page 2.
- **Step 3's table-as-blocks** on mobile: `display: block` on `tr`/`td` loses the `th` header; give each cell its label in markup that is hidden on desktop, or keep the stacked layout on a separate element — check the e2e `overdueRows` locator still counts rows.

---

## Problems found in the spec

None.
