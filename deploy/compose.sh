#!/bin/sh
# Runs Compose on this deployment with the files that suit the container tool: docker compose for Docker,
# podman-compose with compose.podman.yaml for Podman. Use it as "deploy/compose.sh up -d".
#
#   CONTAINER_TOOL=docker|podman   default: podman if it is installed, else docker
#   ASF_COMPOSE_FILES              further compose files, separated by colons (for example your own overrides)
set -eu

here=$(cd "$(dirname "$0")" && pwd)
tool=${CONTAINER_TOOL:-$(command -v podman >/dev/null 2>&1 && echo podman || echo docker)}

files="-f $here/compose.yaml"
if [ "$tool" = podman ]; then
    files="$files -f $here/compose.podman.yaml"
fi
old_ifs=$IFS
IFS=:
for extra in ${ASF_COMPOSE_FILES:-}; do
    files="$files -f $extra"
done
IFS=$old_ifs

if [ "$tool" = podman ]; then
    # shellcheck disable=SC2086
    exec podman-compose $files "$@"
fi
# shellcheck disable=SC2086
exec docker compose $files "$@"
