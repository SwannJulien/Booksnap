#!/usr/bin/env bash
#
# Loads the end-to-end fixtures (seed.sql then covers.sql) into a throwaway database
# whose schema already exists. The end-to-end harness calls it; the development database
# gets the demo dataset from reset-dev-db.sh instead, and this script refuses it.
#
#   server/scripts/load-e2e-fixtures.sh --database booksnap_e2e
#
# These files are deliberately kept out of the migrations: they are test data, and have
# no business in a production database.

source "$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)/_lib.sh"

usage() {
    cat <<'EOF'
Usage: load-e2e-fixtures.sh --database NAME [--yes]

  --database NAME  Throwaway database to load. Required, and never the
                   container's $POSTGRES_DB.
  --yes, -y        Do not ask for confirmation if the database already has data.
EOF
}

parse_common_args "$@"
require_throwaway_db
require_schema

dewey="$(db_scalar "SELECT count(*) FROM dewey_category")"
[ "$dewey" -gt 0 ] || die "table dewey_category is empty in $TARGET_DB.
  The books in seed.sql reference Dewey codes; the insert would fail.
  Flyway will not repopulate it: V2 is already recorded as applied.
  Recreate the database with recreate-e2e-db.sh and let the backend build its schema."

books="$(db_scalar "SELECT count(*) FROM book")"
if [ "$books" -gt 0 ]; then
    confirm "The database already holds $books book(s). seed.sql will fail on the
   unique constraints (author_name_key, genre_name_key, cover_pkey…).
   Recreate the database with recreate-e2e-db.sh instead."
fi

info "loading seed.sql"
db_run_file "$SQL_DIR/seed.sql"
ok "seed.sql"

info "loading covers.sql"
db_run_file "$SQL_DIR/covers.sql"
ok "covers.sql"

print_counts
