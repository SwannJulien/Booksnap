#!/usr/bin/env bash
# Runs on the instance, from cron: reloads the demo dataset, then restarts the backend to
# close every session (docs/adr/0014).
set -euo pipefail
cd "$(dirname "$0")/.."

exec 9>/tmp/booksnap-ops.lock
flock 9

server/scripts/reset-dev-db.sh --yes > /dev/null
docker compose restart backend > /dev/null 2>&1
echo "demo reset"
