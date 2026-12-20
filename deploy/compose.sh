#!/bin/sh
# Runs Compose on this deployment: podman-compose, with compose.podman.yaml. Use it as "deploy/compose.sh up -d".
#
#   ASF_COMPOSE_FILES   further compose files, separated by colons (for example your own overrides)
set -eu

here=$(cd "$(dirname "$0")" && pwd)

files="-f $here/compose.yaml -f $here/compose.podman.yaml"
old_ifs=$IFS
IFS=:
for extra in ${ASF_COMPOSE_FILES:-}; do
    files="$files -f $extra"
done
IFS=$old_ifs

# shellcheck disable=SC2086
exec podman-compose $files "$@"
