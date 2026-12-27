#!/bin/sh
# Runs Compose on this deployment: podman-compose, with compose.podman.yaml. Use it as "deploy/compose.sh up -d".
# ASF_SANDBOX_PLATFORM in deploy/.env says where sandboxes run: container-tool, the default, or kubernetes.
#
#   ASF_COMPOSE_FILES   further compose files, separated by colons (for example your own overrides)
set -eu

here=$(cd "$(dirname "$0")" && pwd)

platform=
if [ -f "$here/.env" ]; then
    platform=$(sed -n 's/^ASF_SANDBOX_PLATFORM=//p' "$here/.env" | tail -n 1)
fi
case ${platform:-container-tool} in
    container-tool) sandboxes=$here/compose.socket.yaml ;;
    kubernetes) sandboxes=$here/compose.kubernetes.yaml ;;
    *) echo "$0: ASF_SANDBOX_PLATFORM in $here/.env is '$platform', not container-tool or kubernetes" >&2; exit 2 ;;
esac

files="-f $here/compose.yaml -f $here/compose.podman.yaml -f $sandboxes"
old_ifs=$IFS
IFS=:
for extra in ${ASF_COMPOSE_FILES:-}; do
    files="$files -f $extra"
done
IFS=$old_ifs

# shellcheck disable=SC2086
exec podman-compose $files "$@"
