# Mode démo — notes

- **`TRUNCATE … CASCADE` ne suit que les tables qui référencent celles de la liste : une table seulement référencée (`library`, `cover`) n'est vidée que si elle y est nommée** — au 2026-12-15, `reset.sql` ne nomme ni l'une ni l'autre
  `server/sql/reset.sql` (liste du `TRUNCATE`), `\d library` (aucune clé étrangère sortante).
  Found: plan US-01, 2026-12-15. Affects: toute table ajoutée au schéma — à ajouter à `reset.sql`, sinon elle survit à la remise à zéro.

- **Le journal date ses lignes par le défaut de colonne `occurred_at DEFAULT now()` ; aucun trigger ne l'écrit, et `detail.returned_at` / `detail.lost_at` valent aussi `now()`**
  `server/src/main/resources/db/migration/V10__lifecycle_event.sql` (`CREATE TABLE lifecycle_event`), `V14__borrowing_lost_triggers.sql` (`fn_log_borrowing_event`).
  Found: plan US-01, 2026-12-15. Affects: tout chargement de données passées en SQL — sans précaution, tout l'historique est daté du jour du chargement.

- **L'historique n'apparie un `copy_status_changed` à son événement métier que s'ils ont exactement le même `occurredAt`**
  `server/src/main/java/net/booksnap/domain/lifecycle/repository/LifecycleEventRepository.java` (`NOT_A_TWIN`).
  Found: plan US-01, 2026-12-15. Affects: quiconque écrit ou date des événements autrement que par une seule instruction — l'historique montre alors deux lignes par emprunt.

- **psql ne substitue pas ses variables (`:'name'`) à l'intérieur d'un corps `$$ … $$`**
  `server/sql/e2e-accounts.sql` (n'utilise `:'password'` qu'hors bloc), `server/scripts/load-e2e-accounts.sh` (`-v password=`).
  Found: plan US-01, 2026-12-15. Affects: tout fichier SQL chargé par `db_exec -v` qui contient un bloc `DO` — passer la valeur par `set_config` et la relire par `current_setting`.

- **Les ordonnanceurs lisent `LocalDate.now()`, le tableau de bord lit le bean `Clock`**
  `OverdueBorrowingScheduler.markOverdueBorrowings`, `HoldExpirationScheduler.expireUncollectedHolds`, `DashboardServiceImpl` (`LocalDate.now(clock)`).
  Found: plan US-01, 2026-12-15. Affects: un test qui mocke `Clock` ne déplace pas les retards ni les expirations.

- **Le conteneur PostgreSQL de développement est en UTC, l'hôte et la JVM en Europe/Madrid ; seule la CI fixe `TZ` des deux côtés**
  `docker-compose.yml` (service `db`, pas de `TZ`), `.github/workflows/ci.yml` (`TZ: Europe/Madrid`).
  Found: plan US-01, 2026-12-15. Affects: `CURRENT_DATE` dans un script psql peut différer du « aujourd'hui » du backend entre minuit et 1 h/2 h ; un horodatage proche de minuit change de jour à la lecture.

- **En CI, tout script de `server/scripts/` a besoin de `BOOKSNAP_CONTAINER: ${{ job.services.postgres.id }}` sur son étape** — le conteneur ne s'appelle pas `booksnap-postgres`, et le contexte `job` n'est pas disponible dans le `env` du job
  `.github/workflows/ci.yml` (étape « Load the development fixtures »), `server/scripts/_lib.sh` (`CONTAINER`).
  Found: plan US-01, 2026-12-15. Affects: toute étape, et tout test du backend, qui appelle ces scripts en CI.

- **`psql -1 -f -` valide ce qu'il a reçu quand le producteur du tube échoue** — une fin de fichier n'est pas une erreur : la transaction unique se termine par `COMMIT`, et seul le code de sortie du tube (`pipefail`) signale l'échec
  `server/scripts/reset-dev-db.sh` (boucle `for … done | db_exec -q -1 … -f -`) ; reproduit par `(echo "CREATE TABLE t(x int);"; exit 1) | psql -1 -f -`, table validée.
  Found: review US-01, 2026-12-15. Affects: tout script qui assemble plusieurs fichiers SQL sur l'entrée de `db_exec -1` — vérifier les fichiers avant d'ouvrir le tube.
