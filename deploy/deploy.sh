#!/usr/bin/env bash
# Runs on the instance: switches it to a commit of main whose images are on GHCR.
#   deploy/deploy.sh <commit sha>
# Also the forced command of the deploy key in ~/.ssh/authorized_keys, which receives the
# sha in SSH_ORIGINAL_COMMAND.
set -euo pipefail

# Everything sits in main(): the checkout below rewrites this file while bash is reading it.
main() {
    local sha="${1:-${SSH_ORIGINAL_COMMAND:-}}"
    [[ "$sha" =~ ^[0-9a-f]{40}$ ]] || { echo "usage: deploy.sh <40-character commit sha>" >&2; exit 2; }
    cd "$(dirname "$0")/.."

    exec 9>/tmp/booksnap-ops.lock
    flock 9

    git fetch --quiet origin
    git checkout --quiet --detach "$sha"

    if grep -q '^IMAGE_TAG=' .env; then
        sed -i "s/^IMAGE_TAG=.*/IMAGE_TAG=$sha/" .env
    else
        echo "IMAGE_TAG=$sha" >> .env
    fi

    docker compose pull --quiet backend frontend
    docker compose up -d --no-build --remove-orphans --wait --wait-timeout 240 \
        || { docker compose ps; docker compose logs --tail 80 backend; exit 1; }

    docker image prune -af --filter until=168h > /dev/null
    echo "deployed $sha"
}

main "$@"
exit
