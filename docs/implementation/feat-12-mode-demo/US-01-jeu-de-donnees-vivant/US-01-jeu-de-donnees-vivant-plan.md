# US-01 — Plan d'implémentation

[← Spec](US-01-jeu-de-donnees-vivant-spec.md) · [← Feature](../README.md)

> Jetable. La spec est le document durable ; ce plan est un chemin à travers le
> code tel qu'il était le 2026-12-15 et peut être supprimé une fois la story livrée.

## État des lieux

- **Aucun jeu de démo n'existe.** `server/sql/seed.sql` (10 livres, 22 copies toutes
  `available` dans la bibliothèque 1, 9 élèves, aucun compte du personnel, aucun
  emprunt, aucune réservation) et `server/sql/covers.sql` (10 couvertures Open Library
  en base64, clé ISBN-13, ~28 Ko chacune) sont les seules données de développement.
- **`server/sql/reset.sql` ne vide pas `library`.** Il vide `lifecycle_event`,
  `notification`, `hold`, `borrowing`, `copy`, `book_author`, `book_genre`, `book`,
  `author`, `genre`, `users`, et Dewey ; `auth_identity` part par le `CASCADE` de
  `users`. Mais `library` n'est référencée que *par* d'autres tables : `TRUNCATE …
  CASCADE` ne la touche pas. Une bibliothèque créée par un visiteur et les règles de
  prêt modifiées (`library.borrowing_duration_days`, `pickup_window_days`) survivent
  donc à la remise à zéro, ce que le premier scénario interdit. `cover` n'y est pas
  non plus : `reset-dev-db.sh` le vide à part.
- **`reset-dev-db.sh` lance quatre `psql` séparés** (`reset.sql`, `TRUNCATE cover`,
  `V2`, `seed.sql`, `covers.sql`), chacun en autocommit : un échec au milieu laisse une
  base vidée à moitié rechargée.
- **Les scripts de `server/scripts/`** partagent `_lib.sh` : `parse_common_args`
  (`--database`, `--yes`, rejette tout autre argument), `require_container`,
  `require_throwaway_db` (refuse le `$POSTGRES_DB` du conteneur), `db_exec` (psql dans
  le conteneur, `ON_ERROR_STOP=1`, arguments passés tels quels). Les paramètres hors
  ligne de commande passent par des variables d'environnement (`BOOKSNAP_CONTAINER`,
  `BOOKSNAP_E2E_PASSWORD`, `BOOKSNAP_E2E_BACKEND_PORT`).
- **Le journal date ses lignes par le défaut de colonne.** `lifecycle_event.occurred_at`
  vaut `DEFAULT now()` ; aucune fonction `fn_log_*_event` (`V10`, `V14`, `V16`) ne
  l'écrit. `fn_log_borrowing_event` met aussi `now()` dans `detail.returned_at` et
  `detail.lost_at`. L'acteur vient de `booksnap.actor` (`fn_lifecycle_actor()`),
  `'system'` à défaut.
- **L'historique masque les « jumeaux »** : `LifecycleEventRepository.NOT_A_TWIN`
  écarte un `copy_status_changed` vers ou depuis `borrowed`/`on_hold` quand un événement
  métier de la même copie a **exactement** le même `occurredAt`.
- **Les ordonnanceurs** (`OverdueBorrowingScheduler.markOverdueBorrowings`,
  `HoldExpirationScheduler.expireUncollectedHolds`) lisent `LocalDate.now()`, pas le
  bean `Clock` ; ils tournent à 00:05 et à `ApplicationReadyEvent`. `markOverdue` ne
  prend que `end_date < today` : un emprunt dû le jour J n'est pas en retard ; une
  réservation `active` n'expire que si `end_date < today`.
- **Le tableau de bord** lit `Clock` (`DashboardServiceImpl`, `LocalDate.now(clock)`) ;
  « Most borrowed » et « Top readers » filtrent `b.startDate BETWEEN :from AND :to`
  (`BorrowingRepository.findMostBorrowedBooks`, `findTopReaders`) ; « Overdue loans »
  (`findOldestByStatus`) ne dépend pas de la période.
- **Le conteneur PostgreSQL de développement est en UTC** (`SHOW timezone`), l'hôte et
  la JVM en Europe/Madrid ; la CI fixe `TZ: Europe/Madrid` au service et au job.
  `pgcrypto` existe dans la base de développement (ajouté à la main) mais aucune
  migration ne le crée : une base construite par Flyway (CI, base jetable) ne l'a pas.
- **Chargeurs actuels** : `load-dev-fixtures.sh` (`seed.sql` + `covers.sql`) sert à la
  CI (`.github/workflows/ci.yml:75`) et au harnais e2e
  (`web/test/e2e/support/global-setup.js:10`), puis `load-e2e-accounts.sh`. Les
  documents qui le citent : `.claude/CLAUDE.md`, `README.md` (étape 5),
  `server/README.md:72`, `docs/GUIDE-TECHNIQUE.md` (l. 261-281, 314, 438, 518-520,
  857-875), le commentaire du service `db` de `docker-compose.yml`, et
  `.claude/spec/conventions.md` (mise en place e2e et walkthrough).
- **Tests du backend** : tous tournent sur la base de développement, `@SpringBootTest`,
  presque tous `@Transactional`. À la lecture, aucun ne dépend des élèves ni des livres
  de `seed.sql` : ils créent leurs données (noms et emails suffixés d'un UUID), ne lisent
  que `Preschool` et `Primary` par leur nom, et ceux qui comptent sur une période datent
  leurs emprunts en 2054 avec un `Clock` mocké (`DashboardTest`). Trois lectures
  « prennent la première ligne » et doivent rester sûres sur le jeu de démo :
  `DashboardTest` (`SELECT id FROM book ORDER BY id LIMIT 1`), `DeactivationHoldRaceTest`
  (`SELECT id FROM library ORDER BY id LIMIT 1`), `LibraryTest.copiesFollowTheNewName`
  (une copie non supprimée de Preschool, n'importe laquelle). Aucun test n'existe sur
  les scripts.

---

## Choix de conception

- **L'historique passé est daté par un trigger d'horloge temporaire, créé et supprimé
  dans la transaction du chargement** — le chargeur rejoue chaque opération (emprunt,
  retour, réservation, suppression) dans l'ordre chronologique, à travers les vrais
  triggers ; avant chaque opération il fixe `demo.clock` (`set_config(…, true)`), et un
  trigger `BEFORE INSERT` sur `lifecycle_event`, présent le temps de la transaction,
  remplace `occurred_at` (et `detail.returned_at` / `detail.lost_at` quand ils
  existent) par cette horloge. Rejetés : (a) charger sous
  `session_replication_role = replica` et écrire `copy.status` et les lignes du journal
  à la main — duplique la logique des triggers (statut de la copie,
  `pre_borrow_copy_status`, forme de `detail`, jumeaux à horodatage identique), dérive
  dès qu'un trigger change, désactive aussi les clés étrangères, et contredit
  `docs/adr/0004` (« écrit par des triggers ») ; (b) une migration qui ferait lire à
  `occurred_at` un réglage `booksnap.clock` comme `fn_lifecycle_actor` lit
  `booksnap.actor` — propre, mais laisse en production un moyen d'antidater le journal
  pour servir des données de démonstration, et sort de la portée « jeu de données,
  scripts ». C'est un écart au principe « Flyway possède le schéma » : du DDL hors
  migration, mais net nul et atomique (la transaction échoue → le trigger n'a jamais
  existé). Revenir dessus coûte : réécrire le rejeu du jeu de démo, rien d'autre (aucune
  donnée persistée n'en dépend). Stories suivantes : aucune ; feat-13 rejoue la même
  commande.

- **Les scénarios sont prouvés par un test du backend qui travaille sur sa propre base
  jetable** — `DemoDatasetTest` démarre un contexte Spring sur `booksnap_demo_test`
  (recréée avant le contexte par `scripts/recreate-e2e-db.sh`, schéma construit par
  Flyway au démarrage), lance la vraie commande `scripts/reset-dev-db.sh --database
  booksnap_demo_test --yes` par `ProcessBuilder`, puis lit la base par `JdbcTemplate` et
  l'API par MockMvc. Rejetés : tester sur la base de développement (le test l'effacerait,
  critère 5) ; un second backend dans le harnais e2e sur une base de démo (lourd, et la
  story n'a pas d'interface) ; un script shell hors de la suite (la CI ne le lancerait
  pas). Écart au motif établi : aucun test du backend ne change de base ni n'appelle de
  script aujourd'hui. Conséquence : la suite du backend exige désormais le CLI `docker`
  et, en CI, `BOOKSNAP_CONTAINER` sur l'étape « Test ». Revenir dessus coûte : déplacer
  ce test, rien dans le code de production. Stories suivantes : aucune.

- **`load-dev-fixtures.sh` devient `load-e2e-fixtures.sh` et refuse la base de
  développement ; `reset-dev-db.sh` est le seul chargeur du jeu de démo, y compris sur
  un volume neuf** — après la story, `seed.sql` ne sert plus qu'aux tests de bout en bout
  (glossaire : « seed (that is the end-to-end set) ») ; garder le nom laisserait la
  documentation dire « après `down -v`, lancez `load-dev-fixtures.sh` » et remplir la
  base de développement avec le jeu de bout en bout. `reset-dev-db.sh` fonctionne déjà
  sur un schéma que Flyway vient de construire (critère 4). Rejeté : garder le nom et le
  rôle actuels en ne changeant que la CI. Change un contrat hors de la story :
  `global-setup.js`, `ci.yml` et cinq documents. Revenir dessus coûte : un renommage.
  Stories suivantes : US-02 à US-05 utilisent déjà `reset-dev-db.sh --yes` dans leurs
  mises en place.

---

## Carte des tests

Section autonome : elle est remise seule à l'auteur des tests.

Tous les scénarios sont prouvés par **une seule classe**,
`server/src/test/java/net/booksnap/demo/DemoDatasetTest.java`, au niveau **back
integration** (`@SpringBootTest` + `@AutoConfigureMockMvc`), sur une base **jetable**
`booksnap_demo_test`, jamais la base de développement. Nommer chaque test
`feat-12: <titre du scénario en anglais>` dans `@DisplayName`.

**Mise en place commune de la classe** (aucun précédent dans le dépôt, à écrire) :

- **Créer la base avant le contexte** : dans une méthode `static`
  `@DynamicPropertySource`, lancer `bash scripts/recreate-e2e-db.sh --database
  booksnap_demo_test` (répertoire de travail : `server/`, celui de Maven ; le script
  refuse le `$POSTGRES_DB` du conteneur et passe par `docker exec`, le conteneur est
  `$BOOKSNAP_CONTAINER` ou `booksnap-postgres`), échouer avec la sortie du script si le
  code retour n'est pas 0, puis enregistrer `POSTGRES_DB=booksnap_demo_test` et
  `booksnap.bootstrap.admin.email=` (vide : sinon le bootstrap de `server/.env` crée un
  administrateur dans la base, comme `run-e2e-backend.sh` l'évite). Flyway construit
  alors le schéma au démarrage du contexte : la première remise à zéro tourne sur un
  schéma neuf (le cas de la CI).
- **Pas de `@Transactional`** : la commande valide ses écritures ; la base est jetable,
  `lifecycle_event` peut y garder ses lignes.
- **Le jour J est fixé** : `J = 2054-03-01` (un 1er du mois : le cas où « This month »
  ne contient que J). `@MockitoBean Clock` réglé sur J à midi dans la zone par défaut
  (comme `DashboardTest.today`), pour le tableau de bord.
- **La commande** : `bash scripts/reset-dev-db.sh --database booksnap_demo_test --yes`,
  répertoire `server/`, variable d'environnement `BOOKSNAP_DEMO_TODAY=<J au format
  YYYY-MM-DD>` (le jour du chargement ; sans elle, la date de l'hôte). Code retour 0
  attendu ; afficher sa sortie en cas d'échec. Une remise à zéro dure quelques secondes :
  la lancer une fois à J (`@BeforeAll` avec `@TestInstance(PER_CLASS)`, ou paresseusement)
  et que les tests qui la relancent (scénarios 1 et 15) la terminent par une remise à
  zéro à J.
- **Lecture** : `JdbcTemplate` injecté (il pointe sur la base jetable). Appels d'API
  avec `user("admin@example.com").roles("ADMIN")` sauf mention contraire ; écritures
  avec `csrf()`.
- **Repères de schéma** : `borrowing.status` ∈ `borrowed`, `overdue`, `returned`,
  `lost` ; `hold.status` ∈ `pending`, `active`, `fulfilled`, `expired`, `cancelled` ;
  `copy.status` ∈ `available`, `borrowed`, `on_hold`, `damaged`, `lost` ;
  `users.role` ∈ `user`, `librarian`, `admin` ; actif = `is_active = true` ;
  `users.key_stage` ∈ `pre_school`, `ks_1` … `ks_5` ; `users.house` texte. Couverture
  d'un livre : ligne de `cover` dont `isbn = COALESCE(NULLIF(isbn13,''),
  NULLIF(isbn10,''))`. Le jour de retour d'un emprunt rendu est
  `borrowing.last_modified_date` (le chargeur l'écrit comme l'application).

| Scénario | Niveau | Fichier de test | Pilote | Mise en place |
|---|---|---|---|---|
| la remise à zéro charge le jeu de démo et garde le schéma | back integration | `server/src/test/java/net/booksnap/demo/DemoDatasetTest.java` | `reset-dev-db.sh --database booksnap_demo_test --yes` ; SQL : `flyway_schema_history` (toutes colonnes, avant/après), `library`, `users`, `book`, `dewey_category` | Base après une remise à zéro à J ; y ajouter par SQL des données « d'avant » reconnaissables (une bibliothèque au nom unique, un élève, un livre, des règles de prêt modifiées sur Preschool) ; relancer la commande ; aucune n'existe plus, les règles de Preschool sont revenues, `admin@example.com` existe, `flyway_schema_history` est identique, `dewey_category` non vide |
| le jeu de démo contient deux bibliothèques qui ont chacune des copies | back integration | idem | SQL sur `library`, `copy` (`deleted_at IS NULL`) | Remise à zéro à J |
| le jeu de démo contient au moins 25 livres qui ont tous une couverture | back integration | idem | SQL sur `book` (`deleted_at IS NULL`, `is_fiction` vrai et faux), `cover` | Remise à zéro à J |
| le jeu de démo répartit les élèves dans les quatre maisons et tous les niveaux | back integration | idem | SQL sur `users` (`role = 'user'`) | Remise à zéro à J |
| le jeu de démo crée les deux comptes de démo et deux autres bibliothécaires | back integration | idem | `POST /api/v1/auth/login` avec `csrf()`, corps `{"email","password"}` → 200, réponse `firstName`, `lastName`, `role` (`admin` / `librarian`), sans principal mocké ; SQL sur `users` pour l'état actif et les autres bibliothécaires | Remise à zéro à J |
| le jeu de démo contient des emprunts à l'heure, dus aujourd'hui et dus demain | back integration | idem | SQL sur `borrowing` (`status = 'borrowed'`, `end_date` comparée à J) | Remise à zéro à J |
| le jeu de démo contient des emprunts en retard dans chaque bibliothèque | back integration | idem | SQL sur `borrowing` (`status = 'overdue'`) joint à `copy.library_id` | Remise à zéro à J ; le contexte (et ses ordonnanceurs de démarrage) a démarré **avant** le chargement : le statut `overdue` vient du chargement seul |
| le jeu de démo contient une file d'attente de réservations sur un même livre | back integration | idem | SQL sur `hold` (`status = 'pending'`, groupé par `book_id`, `library_id`) | Remise à zéro à J |
| le jeu de démo contient des réservations à retirer qui se terminent aujourd'hui et demain | back integration | idem | SQL sur `hold` (`status = 'active'`, `end_date`) joint à `copy.status` par `hold.copy_id` | Remise à zéro à J |
| le jeu de démo contient des réservations servies, expirées et annulées | back integration | idem | SQL sur `hold.status` | Remise à zéro à J |
| le jeu de démo contient une copie abîmée, une copie perdue et un emprunt perdu | back integration | idem | SQL sur `copy` (`deleted_at IS NULL`, `status`), `borrowing.status = 'lost'` | Remise à zéro à J |
| le jeu de démo remplit l'archive d'un livre et d'une copie supprimés | back integration | idem | `GET /api/v1/archive/books` et `GET /api/v1/archive/copies` (réponse paginée `data`, `page`) ; la copie listée a un `bookId` dont le livre est non supprimé (SQL) | Remise à zéro à J |
| le jeu de démo contient des emprunts rendus sur chacun des douze derniers mois | back integration | idem | SQL sur `borrowing` (`status = 'returned'`, `start_date`) | Remise à zéro à J. Les « 12 mois qui précèdent J » : les 12 mois calendaires avant le mois de J (février 2054 à mars 2053) ; vérifier aussi un emprunt (tout statut) avec `start_date = J` |
| l'historique d'un emprunt passé est daté de l'emprunt, pas du chargement | back integration | idem | `GET /api/v1/copies/{copyId}/history?size=200` (paginé : `data[]` avec `type`, `occurredAt`, `student.id`, `detail.start_date`) | Remise à zéro à J ; choisir par SQL un emprunt `returned` dont `start_date` D est à plus de 30 jours de J ; R = `last_modified_date::date`. Les événements `borrowed` et `returned` de cet emprunt (même `student.id`, `detail.start_date` = D) sont datés D et R ; aucun n'est daté du jour réel d'exécution ni de J |
| deux remises à zéro à un jour d'écart montrent les mêmes situations décalées d'un jour | back integration | idem | La commande deux fois, `BOOKSNAP_DEMO_TODAY` = J puis J+1 ; SQL : pour chaque `borrowing` (par `id`) `status`, `start_date - jour`, `end_date - jour` ; pour chaque `hold` (par `id`) `status`, `start_date - jour`, `end_date - jour`, `created_date::date - jour` ; comptes de `borrowing`, `hold`, `copy`, `book`, élèves | Les identifiants repartent de 1 à chaque remise à zéro (`RESTART IDENTITY`) : comparer ligne à ligne par `id`. Terminer par une remise à zéro à J |
| le tableau de bord d'un administrateur de démo montre retards et statistiques | back integration | idem | `GET /api/v1/dashboard/overdue-loans` (sans `libraryId`) → `loans` non vide ; `GET /api/v1/dashboard/book-statistics?period=month` → `mostBorrowed` non vide ; `GET /api/v1/dashboard/reader-statistics?period=month` → `topReaders` non vide ; en `admin@example.com` | Remise à zéro à J ; `Clock` mocké sur J (2054-03-01, premier jour du mois). Ces trois réponses alimentent une à une les sections « Overdue loans », « Most borrowed » et « Top readers » de `home-view` ; leur rendu est déjà couvert par `web/test/e2e/dashboard.spec.js` |

### Tests existants que la story change

Aucun identifié à la lecture. La suite du backend tournera ensuite sur le jeu de démo
(base de développement, et en CI) ; si un test échoue parce qu'il dépendait des données
saisies à la main ou de `seed.sql`, c'est ce test qu'il faut corriger, pas le jeu (spec,
« Points de vigilance ») — il revient alors à l'auteur des tests. Candidats à surveiller :
`DashboardTest` (« without a library, the counters cover every library »), qui ajoute une
copie au livre d'`id` le plus petit ; `DeactivationHoldRaceTest`, qui prend la
bibliothèque d'`id` le plus petit ; `LibraryTest` (« copies follow the new name »), qui
prend une copie quelconque de Preschool.

### Non automatisé

Aucun scénario. Le rendu du tableau de bord (scénario 16) est prouvé au niveau de l'API
qui l'alimente ; l'étape 2 de la vérification de bout en bout le regarde dans
l'interface.

---

## Étapes

### 1. `reset.sql` vide aussi `library` et `cover`

`server/sql/reset.sql` : ajouter `library` et `cover` à la liste du `TRUNCATE …
RESTART IDENTITY CASCADE`. `library` en tête des tables référencées suffit, l'ordre
n'importe pas sous `CASCADE`. Supprimer de `server/scripts/reset-dev-db.sh` l'étape
« emptying the cover table » et son commentaire, devenus inutiles.

`RESTART IDENTITY` sur `library` rend les identifiants déterministes (Preschool = 1,
Primary = 2 selon l'ordre d'insertion), ce que le scénario « à un jour d'écart » et
`.claude/spec/conventions.md` (« Preschool (id 1) ») supposent.

### 2. Choisir les livres et produire `server/sql/demo-covers.sql`

Le jeu garde les 10 livres de `seed.sql` (mêmes ISBN, leurs couvertures restent dans
`covers.sql`) et en ajoute une vingtaine, fiction et documentaires, adaptés à une école
(de l'album au lycée, pour couvrir `year_recommendation` de `pre_school` à `ks_5`) :
**31 livres** au total, dont **un sera supprimé** (il en reste 30 ≥ 25).

Pour chaque nouveau livre : ISBN-13 et ISBN-10 réels ; pour un documentaire, un
`code_dewey` qui existe dans `V2__dewey_reference_data.sql` (`book_code_dewey_fkey`) ;
une fiction a `code_dewey` NULL (`non_fiction_requires_dewey`). Télécharger la
couverture **par l'ISBN-13** :
`https://covers.openlibrary.org/b/isbn/<isbn13>-M.jpg?default=false` — `?default=false`
répond 404 au lieu d'une image vide quand Open Library n'a rien ; dans ce cas, changer
de livre (critère 7 : ISBN-13 d'abord, comme `covers.sql`). Écrire
`server/sql/demo-covers.sql` au format exact de `covers.sql` : un en-tête de commentaire
en anglais (source, URL, clé ISBN-13), puis par livre
`INSERT INTO cover (isbn, image, content_type) VALUES ('<isbn13>', decode('<base64>', 'base64'), 'image/jpeg');`.
Le script de téléchargement est jetable (bloc-notes), pas commité : `covers.sql` n'en
a pas non plus. ~20 × 28 Ko ≈ 600 Ko de SQL.

Exige un accès réseau à `covers.openlibrary.org` pendant le build.

### 3. `server/sql/demo.sql` — partie statique

Un fichier, en anglais pour les commentaires, exécuté dans la transaction de l'étape 5
avec la variable psql `today`. Commence par :

```sql
CREATE EXTENSION IF NOT EXISTS pgcrypto;
SELECT set_config('demo.today', :'today', true);
```

**psql ne substitue pas `:'today'` à l'intérieur d'un corps `$$ … $$`** (bloc `DO`,
fonction) : tout code procédural lit `current_setting('demo.today')::date`.

Contenu, toutes dates de la forme `J ± n jours` :

- **Bibliothèques** `Preschool` puis `Primary`, règles par défaut de `V12` (14 jours,
  retrait 7 jours).
- **Personnel** : `admin@example.com` (`admin`, Demo / Administrator) et
  `librarian@example.com` (`librarian`, Demo / Librarian), chacun avec une ligne
  `auth_identity (user_id, 'local', crypt('<mot de passe>', gen_salt('bf', 10)))` comme
  `server/sql/e2e-accounts.sql` ; deux autres bibliothécaires actifs, sans
  `auth_identity`. `last_login` NULL partout (US-03 s'appuie sur des comptes de démo
  « jamais connectés »). Staff : `key_stage`, `house`, `parent_email` NULL.
- **Élèves** : 42, dont 40 actifs et 2 avec `is_active = false` ; maisons Goya,
  Velazquez, Picasso, Dali toutes représentées ; chacun des six `key_stage` représenté
  parmi les actifs ; `genre` `female`/`male` ; email et `parent_email` en
  `@example.com` (critère 6 — aucun autre domaine nulle part dans le jeu).
- **Catalogue** : auteurs, genres, `book`, `book_author`, `book_genre` comme
  `seed.sql` mais avec des identifiants obtenus par sous-requête (`SELECT id FROM author
  WHERE name = …`) plutôt que des littéraux, pour qu'un livre ajouté plus tard ne décale
  rien. Le livre qui sera supprimé **ne doit pas être le premier inséré** (`DashboardTest`
  prend `ORDER BY id LIMIT 1`).
- **Copies** : ~70, réparties dans les deux bibliothèques, au moins 10 non supprimées
  dans chacune, `identification_code` sur le modèle de `seed.sql` (`FIC-ROW`).

Les insertions de `book` et de `copy` passent elles aussi par le trigger d'horloge de
l'étape 4 : créer ce trigger **avant** le catalogue et fixer l'horloge à J-420 pour que
`book_created` / `copy_created` ouvrent l'historique avant le premier emprunt.

### 4. `server/sql/demo.sql` — rejeu daté de l'activité

```sql
CREATE FUNCTION demo_dataset_clock() RETURNS trigger LANGUAGE plpgsql AS $$ … $$;
CREATE TRIGGER trg_demo_dataset_clock BEFORE INSERT ON lifecycle_event
    FOR EACH ROW EXECUTE FUNCTION demo_dataset_clock();
-- … activity …
DROP TRIGGER trg_demo_dataset_clock ON lifecycle_event;
DROP FUNCTION demo_dataset_clock();
```

La fonction : si `current_setting('demo.clock', true)` n'est pas vide, `NEW.occurred_at`
prend cette valeur, et `detail.returned_at` / `detail.lost_at` aussi quand ils sont
présents. Commenter en une ligne pourquoi ce trigger existe (le journal date par
`now()`, et refuse `UPDATE`).

Puis, dans des blocs `DO` déterministes — **aucun `random()`, aucun calcul calendaire**
(`date_trunc`, `interval '1 month'`, jour du mois) : seulement `J ± constante entière`,
sinon deux chargements à un jour d'écart ne donnent plus les mêmes offsets. Avant chaque
opération : `set_config('demo.clock', <horodatage>, true)` et
`set_config('booksnap.actor', <email>, true)` (bibliothécaires de démo et autres pour
les actes du personnel, `''` → `system` pour les retards et expirations). Les
horodatages sont **en milieu de journée (entre 09:00 et 17:00)** : le conteneur est en
UTC, la JVM en Europe/Madrid, et un horodatage proche de minuit changerait de jour à la
lecture. Écrire les colonnes d'audit comme l'application (`created_by`, `created_date`
à l'insertion, `last_modified_by`, `last_modified_date` à chaque mise à jour — le test
d'historique lit le jour du retour dans `borrowing.last_modified_date`).

Dans cet ordre :

1. **Historique rendu**, de J-400 à J-1, par copie, en ordre chronologique :
   `INSERT borrowing` (statut `borrowed`, `end_date = start_date + 14`) à l'horloge du
   départ, puis `UPDATE … SET status = 'returned'` à l'horloge du retour (≤ J-1).
   Quelques retours tardifs passent par `overdue` (à `end_date + 1`, acteur `system`)
   avant `returned`. Invariant à garantir : **aucun écart de plus de 9 jours entre deux
   `start_date` consécutives d'emprunts rendus sur [J-400, J-1]** — tout mois calendaire
   en contient alors au moins 3, quel que soit J. Sur une même copie, un emprunt n'est
   inséré qu'une fois le précédent rendu (`uq_borrowing_one_active_per_copy`), et le
   dernier retour précède le premier usage de la copie à l'étape suivante. Les deux
   élèves désactivés ont des emprunts rendus, rien d'autre. Viser ~250 emprunts rendus,
   les livres populaires plus souvent (classement « Most borrowed » lisible).
2. **Réservations closes** : une `fulfilled` (`INSERT hold` `pending`, `UPDATE` en
   `active` avec `copy_id`, `start_date`, `end_date = start_date + 7`, puis `fulfilled`,
   **puis** `INSERT borrowing` du même élève sur la copie — l'ordre de
   `BorrowingServiceImpl.fulfillHoldOrReject`) ; une `expired` (`pending` → `active` →
   `expired` à `end_date + 1`, acteur `system`). Renseigner `hold.created_date` à
   l'horloge de la pose : c'est l'ordre de la file (`idx_hold_pending_queue`).
3. **Perdus** : un emprunt inséré vers J-40 puis passé `lost` vers J-6 → la copie passe
   `lost`. Sur ce même livre et cette même bibliothèque, dont c'était la seule copie,
   une réservation `pending` posée avant, puis passée `cancelled` dans la foulée (ce que
   fait `HoldServiceImpl.cancelHoldsLeftWithoutCopy`). Une autre copie `available` passée
   `lost` à la main (`UPDATE copy SET status = 'lost'`, autorisé par
   `Status.allowsManualChangeTo`). Une copie passée `damaged` par SQL, sans emprunt en
   cours.
4. **Emprunts en cours** (`borrowed`), avec `end_date = start_date + 14` : au moins un
   dû J (départ J-14), un dû J+1 (départ J-13), au moins 5 dus après J+1, dont au moins
   un **commencé J** (horloge J, milieu de journée).
5. **Retards** : au moins 5, dans les deux bibliothèques, échéances de J-1 ou J-2 à
   J-35 ou plus ancienne : `INSERT` en `borrowed`, puis `UPDATE … SET status = 'overdue'`
   à `end_date + 1`, acteur `system`, `last_modified_by = 'system'` — exactement ce que
   ferait `markOverdue`. Le scénario exige qu'ils soient `overdue` dès le chargement : ne
   rien laisser à l'ordonnanceur.
6. **File d'attente** : un livre dont toutes les copies d'une bibliothèque sont
   empruntées (étape 4.4 ou 4.5), et au moins deux élèves différents en `pending` dessus,
   `created_date` différentes (J-5, J-2). Aucune copie `available` de ce livre dans cette
   bibliothèque (règle de `HoldServiceImpl.createHold`).
7. **À retirer** : deux réservations `pending` → `active` sur une copie disponible,
   fenêtre `start_date = J-7`, `end_date = J` et `start_date = J-6`, `end_date = J+1`.
   La copie passe `on_hold` par `trg_hold_update`.
8. **Suppressions** : un livre (avec un historique d'emprunts rendus, aucun emprunt ni
   réservation en cours) supprimé vers J-20 : `UPDATE book SET deleted_at = t` et ses
   copies `deleted_at = t` **identique** (`BookServiceImpl` le fait ; l'archive des
   copies n'écarte que celles qui portent le `deleted_at` exact du livre). Une copie
   seule d'un livre vivant, sans emprunt en cours, supprimée vers J-10.

Contrôles de cohérence en fin de fichier (un `DO` qui `RAISE EXCEPTION` si une copie
porte un statut contraire à ses emprunts et réservations) : bon marché, et la
transaction échoue au lieu de livrer une démo incohérente.

### 5. `reset-dev-db.sh` : une seule transaction, le jeu de démo, le jour J

`server/scripts/reset-dev-db.sh` :

- Jour du chargement : `TODAY="${BOOKSNAP_DEMO_TODAY:-$(date +%F)}"`, refusé s'il ne
  correspond pas à `YYYY-MM-DD`. La date de **l'hôte**, pas `CURRENT_DATE` du conteneur
  (UTC) : c'est l'hôte qui fait tourner le backend. Le documenter dans `usage`.
- Un seul `psql` en transaction unique : concaténer `reset.sql`, `V2__dewey_reference_data.sql`,
  `covers.sql`, `demo-covers.sql`, `demo.sql` sur l'entrée standard de
  `db_exec -q -1 -v today="$TODAY" -f -`. **Insérer un saut de ligne entre deux
  fichiers** (`reset.sql` finit sans : une ligne de commentaire en fin de fichier
  avalerait la première instruction du suivant). Un échec ne laisse rien : ni base à
  moitié vidée, ni trigger d'horloge.
- `reset.sql` finit en remettant `session_replication_role = 'origin'` : le jeu doit
  être chargé triggers **actifs**. Ne pas déplacer cette ligne.
- Confirmation, `--database`, `--yes` inchangés (critère 1). Mettre à jour l'en-tête et
  `usage` (« reloads Dewey then the demo dataset »). Ajouter à `print_counts` (dans
  `_lib.sh`) les emprunts, réservations et élèves, ou un résumé propre au script.

### 6. `load-e2e-fixtures.sh` remplace `load-dev-fixtures.sh`

`git mv server/scripts/load-dev-fixtures.sh server/scripts/load-e2e-fixtures.sh` ;
`require_throwaway_db` au lieu de `require_container` (`--database` devient obligatoire
et ne peut pas nommer la base de développement) ; en-tête et messages : jeu des tests de
bout en bout. `web/test/e2e/support/global-setup.js` : appeler `load-e2e-fixtures.sh`.
Aucun fichier `*.spec.js` ne change (critère 3).

### 7. CI : le jeu de démo avant les tests du backend

`.github/workflows/ci.yml`, job `backend` :

- L'étape « Load the development fixtures » devient « Load the demo dataset » :
  `bash scripts/reset-dev-db.sh --yes`, avec le même
  `BOOKSNAP_CONTAINER: ${{ job.services.postgres.id }}`. Le commentaire au-dessus de
  « Build the schema » parle du jeu de démo.
- **L'étape « Test » reçoit aussi `BOOKSNAP_CONTAINER`** : `DemoDatasetTest` appelle les
  scripts, qui chercheraient sinon un conteneur `booksnap-postgres` absent en CI. Le
  contexte `job` n'est pas disponible dans le `env` du job : le mettre sur l'étape.

### 8. Charger, puis faire passer la suite du backend sur le jeu de démo

1. Base jetable d'abord : `server/scripts/recreate-e2e-db.sh --database
   booksnap_demo_scratch`, backend lancé une fois dessus (schéma Flyway, comme
   `run-e2e-backend.sh`), puis `reset-dev-db.sh --database booksnap_demo_scratch --yes`
   deux fois (schéma neuf, puis base remplie — critère 4). Contrôler les minimums des
   scénarios par SQL avant d'écrire la moindre ligne de plus.
2. Base de développement : `server/scripts/reset-dev-db.sh --yes`. **Annoncer avant de
   le faire** : les comptes `admin@admin.com`, `librarian@librarian.com` et les emprunts
   saisis à la main disparaissent (spec, « Casse l'existant »). Si un backend tourne sur
   `:8080`, le redémarrer ensuite et se reconnecter.
3. `cd server && ./mvnw -q test` (suite entière, `DemoDatasetTest` compris).

### 9. Documentation

- `.claude/CLAUDE.md` (critère 8) : la section « Integration tests and the dev
  database » décrit le jeu de démo (activité datée relativement au jour du chargement :
  emprunts et réservations autour de ce jour, rendus sur les 13 mois précédents ; ~40
  élèves actifs et 2 désactivés ; `admin@example.com` / `librarian@example.com` et deux
  autres bibliothécaires) à la place de « real loans dated 2026 and 9 active students » ;
  les règles « 2054 » et « désactiver les autres élèves » restent. « Dev database
  scripts » : `reset-dev-db.sh` charge le jeu de démo, sur un volume neuf comme sur une
  base remplie, `BOOKSNAP_DEMO_TODAY` ; `load-e2e-fixtures.sh` ne sert qu'aux tests de
  bout en bout, qui restent sur `seed.sql`. « Database changes » : après un volume neuf,
  `reset-dev-db.sh`. Une ligne : `demo.sql` crée et supprime un trigger sur
  `lifecycle_event` dans sa transaction — ce n'est pas une exception à Flyway qui
  persiste. « Tooling » (CI) : le job charge le jeu de démo par `reset-dev-db.sh`, et la
  suite du backend appelle `docker` (`DemoDatasetTest`). Retirer la phrase sur
  `reset.sql` qui « leaves `cover` untouched ».
- `.claude/spec/conventions.md` : mise en place e2e (`seed.sql`, pas le jeu de démo) ;
  walkthrough (le jeu de démo donne Preschool, Primary, élèves, livres et les comptes
  `admin@example.com` / `librarian@example.com` — plus besoin de promouvoir un élève).
- `README.md` étape 5, `server/README.md:72`, `docs/GUIDE-TECHNIQUE.md` (en français),
  commentaire du service `db` de `docker-compose.yml` : `reset-dev-db.sh` à la place de
  `load-dev-fixtures.sh` / `seed.sql`.

### 10. Vérifications de fin

`./mvnw -q test` depuis `server/` ; `npm run lint` dans `web/` (seul
`global-setup.js` a changé) ; **la suite de bout en bout entière** (`npm run test:e2e`
dans `web/`), et pas seulement des fichiers choisis : `global-setup.js` est commun à
tous (critère 3).

---

## Traçabilité des critères d'acceptation

| Critère de la spec | Étape |
|---|---|
| `reset-dev-db.sh` charge le jeu de démo, garde `--database` et `--yes` | 1, 3, 4, 5 |
| La CI charge le jeu de démo avant les tests du backend, et ils y passent | 7, 8 |
| Le harnais e2e charge toujours `seed.sql` et `e2e-accounts.sql` ; suite e2e sans modifier ses specs | 6, 10 |
| Chargement sans erreur sur schéma neuf et sur base remplie | 1, 5, 8.1 (et scénarios 1 et 15 de la carte) |
| Aucun test ne charge le jeu dans la base de développement | carte des tests (`booksnap_demo_test`, `recreate-e2e-db.sh` refuse la base de développement), 6 |
| Aucun email hors `example.com` | 3 |
| Couvertures Open Library, ISBN-13 d'abord | 2 |
| `.claude/CLAUDE.md` décrit la base telle que le jeu la laisse | 9 |
| Critères permanents | 8, 10 (pas de nouvel endpoint, pas de migration) |

Étape sans critère : la documentation hors `CLAUDE.md` (étape 9, deuxième et troisième
puces) — conséquence du renommage de l'étape 6, sans quoi elle mentirait.

---

## Où ça risque de casser

- **`:'today'` dans un `DO`** : psql ne substitue pas dans `$$ … $$` ; l'erreur est une
  syntaxe invalide près de `:`. Étape 3.
- **Fichiers concaténés** : `reset.sql` finit sans saut de ligne ; sans séparateur,
  l'erreur est une instruction silencieusement commentée, pas un échec. Étape 5.
- **Chevauchement d'emprunts sur une copie** → violation de
  `uq_borrowing_one_active_per_copy`, ou une copie qui finit `borrowed` sans emprunt en
  cours (insertion d'un emprunt rendu après un emprunt en cours). Le contrôle de fin
  d'étape 4 l'attrape.
- **Doublons dans l'historique** : si `copy_status_changed` et l'événement métier n'ont
  pas exactement le même `occurred_at`, `NOT_A_TWIN` ne les apparie plus et l'historique
  montre deux lignes par emprunt. Avec le trigger d'horloge, les deux reçoivent la même
  valeur ; un horodatage calculé ligne à ligne (`clock_timestamp()`) casserait cela.
- **Relativité** : un `date_trunc` ou un « 5 de chaque mois » passe tous les scénarios
  sauf « à un jour d'écart ».
- **Fuseaux** : la session psql du conteneur est en UTC, la JVM à Madrid (UTC+1/+2) :
  un événement écrit à 23:30 se lit le lendemain. D'où le milieu de journée (étape 4),
  et la date de l'hôte plutôt que `CURRENT_DATE` pour J (étape 5).
- **`DemoDatasetTest` au démarrage** : base inexistante au moment où Flyway démarre
  (la créer dans `@DynamicPropertySource`, pas dans `@BeforeAll`) ; bootstrap
  administrateur de `server/.env` qui échoue ou crée un compte ; en CI,
  « container booksnap-postgres is not running » si `BOOKSNAP_CONTAINER` manque à
  l'étape « Test ».
- **Couvertures** : pas de réseau, ou une image grise de 1×1 si `?default=false` est
  oublié.
- **Suite du backend sur le jeu de démo** : les trois tests « première ligne » cités
  dans la carte ; sinon un test qui supposait l'absence de retards ou de réservations.
- **Lendemain du chargement** : au premier démarrage du backend un autre jour, les
  ordonnanceurs passent en retard les emprunts dus la veille et expirent les
  réservations dont la fenêtre est finie. C'est le comportement normal, pas un défaut du
  jeu ; la démo le corrige par sa remise à zéro quotidienne (feat-13).

---

## Problèmes trouvés dans la spec

Aucun. Une précision sans conséquence sur le plan : « pour chacun des 12 mois qui
précèdent J » se lit ici comme les 12 mois calendaires avant le mois de J ; l'invariant
de l'étape 4.1 (aucun écart de plus de 9 jours) satisfait aussi la lecture « 12 fenêtres
de 30 jours ».
