# Spec conventions

Used by the `spec`, `plan` and `build` skills. Edit freely — these are read,
not enforced. Project-wide facts — languages, commands, how the app runs, what
must not be run — live in the project's agent instructions (`.claude/CLAUDE.md`),
not here.

## Documents

- **Specs root**: `docs/implementation/` — one folder per feature `feat-NN-<slug>/`,
  holding `README.md` and one folder per story `US-NN-<slug>/` with
  `US-NN-<slug>-spec.md` and `US-NN-<slug>-plan.md` inside. `/pr` removes the
  feature folder before the pull request; older folders that predate this
  layout stay as they are
- **Pre-specs**: `docs/backlog/<slug>/pre-spec.md` — raw input to `spec`, not a
  spec. Once a feature is specified, its pre-spec stays where it is.
- **Numbering**: features from `feat-01`, each new one the highest number in
  the folders, the branches or the git history plus one — the history still
  says `FEAT01` to `FEAT11`; stories per feature folder, from `US-01`
- **Branches**: one per feature, `feat-NN-<slug>` like its folder, created from
  the up-to-date `main` when the spec is written. A new feature starts only
  once every earlier one is merged; `/pr` opens the pull request, the user
  merges it
- **Glossary**: `docs/GLOSSARY.md`, written in English (the one exception to
  French under `docs/`)

## Layers

- `db` — Flyway migrations in `server/src/main/resources/db/migration`, and the
  triggers they define
- `back` — Spring Boot, `server/`
- `front` — Lit web components, `web/`

## Tests

Every scenario in a spec becomes at least one automated test. Commands are in
the agent instructions; this section says which level proves what.

| Level | Proves | Lives in | Harness |
|---|---|---|---|
| back unit | one class's logic, collaborators mocked | `server/src/test/java/**/*Test.java` | JUnit 5 + Mockito |
| back integration | an endpoint through the real filter chain, services, Flyway schema and triggers: status code, JSON body, rows written | `server/src/test/java/**/*Test.java`, `@SpringBootTest` + `@AutoConfigureMockMvc` | Spring Boot Test, MockMvc, against the dev database |
| front component | a Lit component rendered in isolation | — | `missing` |
| end-to-end | the app in a browser, as a librarian or admin drives it, against the real backend | `web/test/e2e/*.spec.js` | Playwright (`npm run test:e2e` in `web/`), Chromium, throwaway database `booksnap_e2e` |

- **End-to-end setup**: the database container only (`docker compose up -d db`). The
  harness builds its own throwaway database `booksnap_e2e` (schema by Flyway, then the
  end-to-end fixtures `seed.sql`, one account per role — not the demo dataset), starts its own backend and frontend, and
  stops them at the end. A second instance runs in demo mode (`:8181`/`:5181`, database
  `booksnap_e2e_demo` loaded with the demo dataset), for the demo-mode specs only.
- **Whole end-to-end suite**: runs once per feature, at `/pr`. A story runs the
  back tests whole (`./mvnw -q test`) and, at end-to-end, only the files its test
  map names (`npm run test:e2e -- test/e2e/<file>.spec.js …` in `web/`)
- **Back integration hazard**: the back tests run against the dev database, and
  `lifecycle_event` is append-only — a test that commits leaves journal rows
  that can never be deleted. Prefer tests whose writes roll back. The end-to-end suite
  is not concerned: it runs on the throwaway database.
- **Naming**: every scenario test carries `feat-NN: <scenario title>` in its
  `@DisplayName` (or test description), `feat-NN` being its feature's code, so
  a spec scenario can be found by searching the tests and a test names its
  feature. The title is written in English, whatever the language of the spec:
  specs under `docs/` are in French, test code is not (e.g. the scenario
  "un administrateur se connecte et se voit nommé" becomes
  `feat-02: an administrator signs in and sees their name`)

## Mutation testing

Review runs it once per story, on the files the story changed, and reports the
mutants that survive on the story's lines. Only the pipeline uses it, so its
command lives here, not in the agent instructions.

- **Tool**: PIT (`pitest-maven`, with `pitest-junit5-plugin`), configured in
  `server/pom.xml`
- **Run on chosen files**: from `server/`,
  `./mvnw -q test-compile org.pitest:pitest-maven:mutationCoverage -DtargetClasses=<classes> -DtargetTests=<tests>`
  — both comma-separated fully qualified names, wildcards allowed
  (`net.booksnap.domain.book.service.BookServiceImpl`,
  `net.booksnap.domain.book.*`). `targetClasses`: the production classes the
  story changed. `targetTests`: the test classes in the same packages plus
  every test class the story added or changed; widen to `net.booksnap.*` when
  the classes are exercised from other packages' tests — slower, since every
  back test then runs for coverage
- **Report**: `server/target/pit-reports/mutations.xml` (an HTML report beside
  it). One `<mutation>` per mutant; `status="SURVIVED"` is a survivor, with
  `sourceFile`, `mutatedClass`, `lineNumber` and `description` (the change made).
  `NO_COVERAGE` means no selected test reached the line: widen `targetTests`
  before reading it as a gap
- **Reaches**: `back` only. `front` has no tests below end-to-end, and `db`
  migrations and triggers are SQL, which PIT does not mutate
- **Needs**: the database container (`docker compose up -d db`), as for the
  back tests — it runs them against the dev database, with the same
  `lifecycle_event` hazard. A package takes a few minutes (`domain.book`, 7
  tests: about 3 min)

## End-to-end walkthrough

- **Interface**: the web app (`npm run dev` in `web/`), signed in as the
  librarian or admin the story is about. Every walkthrough step goes through
  it; an outcome the app cannot show is proved by a scenario's test, not by
  the walkthrough. To check that something lasted, reload, sign in again or
  open it from another screen.
- **Setup**: `server/scripts/reset-dev-db.sh --yes` loads the demo dataset: the
  libraries `Preschool` (id 1) and `Primary`, students, books, loans and holds around
  the loading day, and the accounts `admin@example.com` / `booksnap-admin` and
  `librarian@example.com` / `booksnap-librarian`. Other state is prepared in the
  database shell —
  `docker exec booksnap-postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB"'`.
  The shell and the Bruno collection (`server/API/<Controller>/*.bru`) prepare
  state only; they never observe a walkthrough step's outcome.

## Standing acceptance criteria

- [ ] Every scenario has an automated test named `feat-NN: <scenario title>`
- [ ] The whole test suite passes (`./mvnw -q test` from `server/`)
- [ ] If the test map names end-to-end tests: their files pass
      (`npm run test:e2e -- <files>` in `web/`) — the whole end-to-end suite
      runs at `/pr`
- [ ] If `web/` changed: `npm run lint` in `web/` reports no new error
- [ ] A new endpoint has a `.bru` file in `server/API/<Controller>/`; a changed
      contract updates the existing one
- [ ] A schema change is a new `V<n>__….sql`; no applied migration is edited
- [ ] The backend starts with `ddl-auto=validate` passing
- [ ] Comments in code are in English and kept to what the code cannot say
      (`.claude/CLAUDE.md`, "Comments are the exception")
