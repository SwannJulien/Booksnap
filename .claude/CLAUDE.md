# BookSnap

School library app: catalog books, manage physical copies, lend them to students, and
queue holds. Spring Boot + PostgreSQL backend (`server/`), Lit web components
frontend (`web/`).

## Code is written in English

Comments, JSDoc, Javadoc, identifiers, commit messages and log lines are in English, on
both sides of the repo. Only the documentation under `docs/` is in French — and a French
plan never carries French comments into the code it describes.

## Comments are the exception

Write as few comments as possible. Good names and small methods come first; a comment
is justified only when the code cannot say it itself — a non-obvious constraint, a
trigger or ordering dependency, a workaround, or a special case that would surprise the
next reader. Do not restate what the code does, do not add Javadoc/JSDoc to
self-explanatory methods, and do not leave section banners or "step 1, step 2" narration.

## Running locally

- **Database**: `docker compose up -d db` (pgadmin on `${PGADMIN_PORT:-5050}` is optional).
- **Backend**: not from the `backend` container. Either the user starts it from the IDE,
  or the agent builds, tests and runs it from the shell — no need to ask. There is no
  Maven on PATH; use the wrapper, always **from `server/`**: spring-dotenv reads
  `server/.env` from the working directory, which is where the database credentials
  come from.

  ```bash
  cd server && ./mvnw -q test                    # whole suite
  cd server && ./mvnw -q test -Dtest=ClassName   # one class
  cd server && ./mvnw spring-boot:run            # backend on :8080 — run in the background
  ```

  The tests are `@SpringBootTest` against the dev database (no Testcontainers, no H2):
  `docker compose up -d db` first. Before starting the backend, check whether `:8080`
  is taken (`ss -ltnp | grep 8080`) — it may be the user's IDE instance. Don't kill it;
  use it, or ask. Stop a backend you started yourself once you are done with it.
- **Frontend**: `npm run dev` in `web/` (Vite, `:5000`, proxies `/api` to `:8080`).
  The agent may run it in the background.
- **End-to-end**: `docker compose up -d db`, then `npm run test:e2e` in `web/`. The
  harness starts its own backend (`:8180`) and frontend (`:5180`) on the throwaway
  database `booksnap_e2e`, rebuilt on every run and left in place afterwards; it never
  touches `:8080`, `:5000` or the development database. The test accounts share the
  password in `web/test/e2e/support/accounts.js`. Tests live in `web/test/e2e/`.
  It also starts a demo-mode instance — backend `:8181` with `--booksnap.demo.enabled=true`,
  frontend `:5181`, throwaway database `booksnap_e2e_demo` loaded with the demo dataset
  (`demo.sql`, not `seed.sql`). Only specs about demo mode use it, through
  `test.use({ baseURL: … DEMO_FRONTEND_PORT })`; every run starts both instances, even on
  one file. Sign in through the form with `{ name: 'Sign in', exact: true }` (as
  `support/sign-in.js` does). The demo instance has no form: its specs sign in with the
  "Sign in as Administrator" / "Sign in as Librarian" buttons, by that accessible name
  (`signInAs` in `covers.spec.js`), so don't rename them.
  One or more files only: `npm run test:e2e -- test/e2e/holds.spec.js` in `web/`.
  - The harness also starts a fake Open Library on `:8190`, which both backends call. A test
    programs it through `support/open-library.js`, never with `page.route`: the browser no
    longer contacts Open Library, so `page.route` sees nothing.
  - `booksnap_e2e` is shared by every spec file of a run, and other specs create loans,
    copies and libraries in it: no absolute figure is stable on "All libraries",
    Preschool or Primary. Work on a library the test creates, or by difference.
  - A library a test creates must not have "Preschool" or "Primary" in its name:
    `loan-rules.spec.js` finds its rows by substring and fails in strict mode.
  - To restart `:8180` during a manual walkthrough, rerun only the last command of
    `server/scripts/run-e2e-backend.sh` (`./mvnw -q spring-boot:run` with its arguments,
    from `server/`). The script itself recreates `booksnap_e2e` and wipes the prepared state.
  - Never run `./mvnw test` while the harness is starting: both compile into
    `server/target`, and the backend suite fails by dozens. Run one, then the other.
  - Traps in the shared `booksnap_e2e`: creating a book refuses a title already present
    (409), so use unique titles; the Author field refuses digits (no hex suffixes);
    Playwright's `fill` respects `maxlength`; "Change Cover" does nothing until
    `cover-upload-bks` knows the demo mode.
  - If every test times out waiting for `#email` on the login page, Vite is serving
    stale optimized deps (`504 Outdated Optimize Dep` in the browser console): delete
    `web/node_modules/.vite/deps` and rerun.
  - `dashboard.spec.js` finds each home card with `getByRole('region', { name: <title> })`,
    its number with `.counter-value`, and the overdue rows with `tbody tr` of the
    "Overdue loans" region. When restyling `counter-cards-bks` or `overdue-loans-bks`, keep
    the `section` with its `aria-labelledby`, the `.counter-value` class and the `<table>`;
    for mobile, change the layout in CSS only.
  - The four statistics cards of the home page (Most borrowed, Top readers, Houses, Key
    stages) are cells of one grid, `.statistics` in `home-view`, fed by two components and
    two requests: `book-statistics-bks` and `reader-statistics-bks` have
    `:host { display: contents }`. Keep each `section` a direct child of its component's
    shadow root; anything else put inside `.statistics`, a spinner included, takes a cell.
- **Integration tests and the dev database**: the dev database holds the demo dataset
  (`server/sql/demo.sql`), whose loans and holds are dated relative to the day it was
  loaded: loans in progress, overdue and due around that day, returned loans over the
  13 months before it, about 40 students, the staff accounts `admin@example.com`,
  `librarian@example.com` and two other librarians. A test that reads "all libraries" over a period dates its
  day and its loans in 2054 (same calendar as 2026). A test that reads a headcount of
  students deactivates the others first (`UPDATE users SET is_active = false WHERE role = 'user'`)
  inside its rolled-back transaction. When fabricating loan history in SQL: a copy carries
  at most one `borrowed` or `overdue` borrowing (`uq_borrowing_one_active_per_copy`), and
  every `INSERT` into `borrowing` sets the copy to `borrowed`, whatever status is inserted.
  Moving a borrowing's `end_date` into the past means moving `start_date` too
  (`borrowing_check`: `start_date <= end_date`). `lifecycle_event.occurred_at` is
  `DEFAULT now()`, written by no trigger: history loaded in SQL is dated the day it is
  loaded unless you date it yourself (as `demo.sql` does).
- **Test traps**: the overdue and hold-expiry schedulers read `LocalDate.now()`, only the
  dashboard reads the `Clock` bean — mocking `Clock` moves neither. The dev PostgreSQL
  container runs in UTC, the host and JVM in Europe/Madrid: `CURRENT_DATE` and the
  backend's today differ around midnight. Four standalone tests build `UserController` and
  `AuthController` by hand: a constructor dependency breaks their compile.
  `with(user(...))` leaves a session-creating repository in the shared Spring context, so a
  later class asserting "no session" fails by run order (`@DirtiesContext`).
  `ApiAuthorizationMatrixTest` really calls every endpoint, external services included.

## Database changes: Flyway owns the schema

Migrations live in `server/src/main/resources/db/migration` (`V<n>__<description>.sql`)
and are applied at backend startup, or by the test suite. To change the schema, add the
next `V<n>`; never edit an applied one — Flyway checksums them and refuses to start.
`ddl-auto=validate`: Hibernate checks entities against the schema and never writes it; a
validation error means they disagree — fix it with a migration, never with `update`. On a
fresh volume the first backend start builds the schema; then load the demo dataset with
`server/scripts/reset-dev-db.sh`.

**The development database's schema is written by Flyway only** — never by hand in psql
or pgadmin, never by Hibernate. `booksnap_db` is the one database that is not rebuilt on
every run (the test databases are), so a hand-made `ALTER` survives there and nowhere
else: local tests and walkthroughs then run on a schema CI never sees. Data, on the other hand, may be written freely (`damaged` copies, test fixtures): the
rule is about the schema. If you suspect drift, compare
`pg_dump -s --no-owner --no-privileges` of `booksnap_db` with `booksnap_e2e`; to rebuild,
drop and recreate `booksnap_db`, start the backend once, then run `reset-dev-db.sh --yes`.

`V1` was generated from the live database, not from `schema.sql`: check a column's real
type before relying on it:

```bash
docker exec booksnap-postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "\d users"'
```

## Case-insensitive columns need `stringtype=unspecified`

`users.email` (domain `email`), `author.name` and `genre.name` are `citext` since `V4`;
the unique indexes refuse case-variant duplicates. **Lookups** depend on
`?stringtype=unspecified` in the JDBC URL: without it pgjdbc types parameters `varchar`,
PostgreSQL compares as case-sensitive `text`, and `findByEmail("Alice@…")` silently returns
empty — no startup or validation error. Entity side, `@Column(columnDefinition = …)` must
name what the driver reports: `"email"` (the domain) for `User.email`, `"citext"` for
`Author.name` and `Genre.name`; the Java type stays `String`.

Names are stored as typed and only `trim()`med before lookup: `citext` folds case, not
whitespace. Don't reintroduce case normalisation in `BookApiMapper`.

### Dev database scripts

Both take `--database NAME` and `--yes`.

- `server/scripts/reset-dev-db.sh` — empties the business tables, reloads Dewey, loads the
  demo dataset, in one transaction; works on a schema Flyway has just built as on a full
  database. Keeps the schema and `flyway_schema_history`. The dataset's dates are
  relative to `BOOKSNAP_DEMO_TODAY` (`YYYY-MM-DD`), the host's date by default.
  `demo.sql` creates and drops a trigger on `lifecycle_event` inside that transaction, to
  date past history: nothing outside Flyway is left in the schema.
- `server/scripts/load-e2e-fixtures.sh` — loads `seed.sql` then `covers.sql`, for the
  end-to-end tests only, which stay on `seed.sql` and `e2e-accounts.sql`. `--database` is
  required, and may not name the development database.

`reset.sql`'s `TRUNCATE … CASCADE` only reaches tables that reference the listed ones: a
new table that is only referenced (as `library`, `cover`) must be named there, or it
survives a reset. `psql -1 -f -` commits what it received when the command feeding the pipe
fails: check the SQL files before opening the pipe.

Do **not** run `server/sql/reset.sql` on its own. It truncates the Dewey tables, and
Flyway will never repopulate them — `V2` is already recorded as applied, so it is not
replayed at startup. `reset-dev-db.sh` reloads them.

## Copy status is owned by database triggers

`copy.status` is not maintained by application code. Triggers (defined in
`V1__baseline_schema.sql`) sync it
from `borrowing` and `hold` changes: creating a borrowing marks the copy `borrowed`,
returning one restores it (a `damaged` copy stays damaged — the pre-borrow status is
captured in `borrowing.pre_borrow_copy_status`), and hold transitions move it in and out
of `on_hold`.

Consequences when writing service code:

- After a write that fires a trigger, the in-memory `Copy` entity is stale. Use
  `saveAndFlush(...)` then `entityManager.refresh(copy)` to see what the trigger wrote.
- When several of these writes happen in one transaction, **flush order determines the
  final status**. Returning a copy and immediately promoting a hold onto it only works if
  the borrowing update reaches the database before the hold update.
- Outside creating a copy, application code writes `copy.status` only to declare it
  `lost` or found again (`Status.allowsManualChangeTo`).
  `damaged` has no API: it is written in psql, and tests write it in SQL too.

## Deleted books and copies are still in the tables

Deleting a book or a copy sets `deleted_at`; the row stays (`docs/adr/0001`). Every read
the API exposes filters `deleted_at IS NULL` **in the query itself** — there is no
`@SQLRestriction`, because the archive reads exactly the rows the filter excludes. A new
query that forgets the filter does not fail: it brings a deleted book back into the
catalogue. Add the filter to every new read of `book` or `copy` — except a statistic that counts
loans without showing the book (`docs/adr/0010`).

`deleted_at` and `status` are independent: a deleted copy stays `available`, and
`isBorrowable()` still says yes. What refuses to lend it is the filtered read, never the
status — don't write a status to mark a copy deleted.

## Auditing

- `created_by` / `last_modified_by` hold an email or `system`, never a foreign key
  (`docs/adr/0003`).
- A `@Modifying` bulk update goes straight to SQL: `AuditingEntityListener` never sees the
  rows, and the audit columns keep the previous writer's name. Set `last_modified_by` and
  `last_modified_date` in the query yourself, as `BorrowingRepository.markOverdue` does.
- The audit timestamps are `timestamp with time zone` in the database and `LocalDateTime`
  in `Auditable`: written with a zone, read without. `ddl-auto=validate` does not flag
  it. Don't compare them across zones without converting.

## Lifecycle journal

`lifecycle_event` is append-only and has no foreign key, on purpose (`docs/adr/0004`):
never add one. A trigger refuses `UPDATE` and `DELETE`, so integration tests cannot clean
up after themselves — they run `@Transactional` and roll back.

A business event writes two rows: a loan writes `copy_status_changed`
(`available → borrowed`) **and** `borrowed`. Count events on `type` (`type = 'borrowed'`),
never with `count(*)` over a book or a copy — that mixes loans, returns, overdue marks and
status changes into a number that looks right and is wrong.

## Queries and controllers

- `users.is_active` is nullable and `NULL` means deactivated: an active account is
  `u.isActive = true`, never `u.isActive <> false`.
- The PostgreSQL enum `key_stage` is declared in school order (`pre_school, ks_1 … ks_5`):
  `ORDER BY` on the column gives school order; on its text, `pre_school` comes last.
- PostgreSQL sorts names byte by byte (musl collation), case first. For a
  case-insensitive order, sort as `LibraryRepository.findAllOrderByNameIgnoreCase` does.
- A missing required `@RequestParam` returns 500, not 400: `GlobalExceptionHandler` has
  no handler for `MissingServletRequestParameterException`. Give the parameter a
  `defaultValue`, or fix the handler. An unknown enum value does return 400.
- A Bean Validation constraint on a `@RequestParam` or `@PathVariable` also gives a 500,
  and `BadRequestException` prefixes its message with "Bad request: ". A 400 with an exact
  message gets its own exception and handler (`QueryParameterTooLongException`). A
  library's `IllegalArgumentException` reaches the client as a 400 with its raw message.
- `handleValidationExceptions` joins every `FieldError` message with `"; "`, in no fixed
  order: a test comparing `$.message` sends one faulty value. `@Email` caps the local part
  at 64 characters and each domain label at 63 — build long test emails accordingly.
- `CreateUserRequest` / `UpdateUserRequest`: `email()`, `house()`, `parentEmail()` return
  the value as received (its length is checked there), `getEmail()`, `getHouse()`,
  `getParentEmail()` the trimmed value to store — always read the getters. Hibernate
  Validator validates a record's `getX()` as the property `x`, never an accessor `x()`.
- `GET /auth/me` returns the principal frozen at sign-in: a renamed user keeps the old name
  in the navigation until they sign in again. Only an email change closes the sessions.

## Decisions

The decisions that are hard to reverse and surprising without context are in `docs/adr/`.
Read the ones that touch what you change; don't reopen one without saying so.

## Frontend conventions

- Lit web components, one folder per component with a sibling `-styles.js`.
- Feature components live in `web/src/features/<domain>/<component>/`, shared ones in
  `web/src/components/`, views in `web/src/views/`.
- Components communicate upward with bubbling, composed `CustomEvent`s. Row action menus emit
  `dropdown-selected-option` with `{ action, data }`, which the view switches on.
- API calls live in `web/src/api/*.js` and throw `Error` on failure. Where the caller
  needs to distinguish HTTP statuses (e.g. a 409 conflict when a copy was borrowed
  concurrently), attach `error.status`.
- Run `npm run lint` in `web/` before finishing. It exits 0 on `main` (the `no-console`
  warnings don't fail it), and CI fails a pull request on any error or unformatted file:
  `npm run format` fixes the formatting.
  It also lints `web/test/e2e/`, and an unused top-level helper is an error
  (`no-unused-vars`), not a warning: deleting a test means deleting the helpers only it used.
- Any 403 from the API shows the user "You do not have permission to do that"
  (`web/src/api/http.js`, `announceRefusal`). A staff-only request must never be sent
  from a page a student can open: create it only when `isStaff()`.
- Vaadin Router reuses a view's element when navigating between two URLs of the same
  route: neither the constructor nor `connectedCallback` runs again, and `onBeforeEnter`
  is called on a throwaway element, not the one on screen. A view that reads its URL
  reads `location` in `updated`, or listens to `vaadin-router-location-changed`.
- A component that lists `sharedStyles` **last** in `static styles = [...]` cannot
  override `sharedStyles`' `input, select { padding, font-size }` with a plain `input`
  or `select` rule: same specificity, and the later sheet wins. Use a more specific
  selector (`select[name='availability']`). This has already bitten `search-bar-bks`
  twice.

## Tooling

- **Playwright is a dev dependency of `web/`.** Installing its Chromium (`pretest:e2e`
  does it) and driving a headless browser need no confirmation. For one-off UI checks,
  write a throwaway script against `npm run dev` rather than a test.
- **CI** (`.github/workflows/ci.yml`, GitHub Actions) runs on every pull request and every
  push to `main`: the backend tests, then the frontend lint and build. End-to-end does not
  run in CI yet. The backend tests need the demo dataset, not just the schema, so
  the job starts the backend once so Flyway builds the schema, then runs
  `reset-dev-db.sh`. A test that only passes on hand-made data in the dev database fails
  there. `DemoDatasetTest` calls the database scripts, so the backend suite needs the
  `docker` CLI, and in CI `BOOKSNAP_CONTAINER` on the step that runs it.

## API testing

Bruno collections in `server/API/<Controller>/*.bru`, one file per endpoint. Add one when
adding an endpoint.
