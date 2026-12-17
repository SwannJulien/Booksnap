#!/usr/bin/env bash
#
# Empties the development database and loads the demo dataset, WITHOUT destroying the
# volume or the schema: works on a schema Flyway has just built as well as on a database
# already full of data.
#
#   server/scripts/reset-dev-db.sh
#
# Why this script rather than sql/reset.sql on its own — reset.sql truncates the
# Dewey tables, and Flyway will NEVER repopulate them: V2 is already recorded as
# applied in flyway_schema_history, so it is not replayed at startup. A bare
# reset.sql therefore leaves a database with no Dewey classification, in which
# no non-fiction book can be created any more.
#
# Everything runs in one transaction: a failure leaves the database as it was.
#
# The demo dataset's dates are relative to the loading day: the host's date, not the
# container's (which runs in UTC), because the host is where the backend runs.
#
# This script does not touch flyway_schema_history: the schema and the migration
# history are kept. To start over from a clean volume, use `docker compose down -v`,
# then start the backend once so that Flyway builds the schema, then run this script.

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_lib.sh"

usage() {
    cat <<'EOF'
Usage: reset-dev-db.sh [--database NAME] [--yes]

  --database NAME  Target database (default: the container's $POSTGRES_DB).
  --yes, -y        Do not ask for confirmation. At your own risk.

Empties all business data, reloads Dewey then the demo dataset.
The schema and flyway_schema_history are kept.

  BOOKSNAP_DEMO_TODAY=YYYY-MM-DD  Loading day the demo dataset's dates are relative
                                  to (default: today's date on this machine).
EOF
}

parse_common_args "$@"
require_container
require_schema

TODAY="${BOOKSNAP_DEMO_TODAY:-$(date +%F)}"
[[ "$TODAY" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] || die "BOOKSNAP_DEMO_TODAY must be YYYY-MM-DD, got: $TODAY"

confirm "All business data will be deleted: libraries, books, copies, borrowings, holds,
   users, covers. This cannot be undone."

info "emptying the database and loading the demo dataset for $TODAY"
# Assembled before psql starts: psql -1 commits whatever it has read when its input ends,
# so a pipe whose producer fails halfway would leave an emptied database behind.
script="$(mktemp)"
trap 'rm -f "$script"' EXIT
for file in "$SQL_DIR/reset.sql" \
            "$MIGRATION_DIR/V2__dewey_reference_data.sql" \
            "$SQL_DIR/covers.sql" \
            "$SQL_DIR/demo-covers.sql" \
            "$SQL_DIR/demo.sql"; do
    [ -f "$file" ] || die "file not found: $file"
    # A file that ends on a comment without a newline would swallow the next file's first line.
    { cat "$file"; printf '\n'; } >> "$script"
done
db_exec -q -1 -v today="$TODAY" -f - < "$script" >/dev/null
ok "demo dataset loaded"

db_exec -c "SELECT
    (SELECT count(*) FROM library)                                   AS libraries,
    (SELECT count(*) FROM book WHERE deleted_at IS NULL)             AS books,
    (SELECT count(*) FROM copy WHERE deleted_at IS NULL)             AS copies,
    (SELECT count(*) FROM users WHERE role = 'user')                 AS students,
    (SELECT count(*) FROM users WHERE role <> 'user')                AS staff,
    (SELECT count(*) FROM borrowing)                                 AS borrowings,
    (SELECT count(*) FROM hold)                                      AS holds,
    (SELECT count(*) FROM cover)                                     AS covers,
    (SELECT count(*) FROM dewey_category)                            AS dewey;"
