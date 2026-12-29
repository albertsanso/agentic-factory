#!/bin/sh
# Runs Compose on this deployment: podman-compose, with compose.podman.yaml. Use it as "deploy/compose.sh up -d".
# ASF_SANDBOX_PLATFORM in deploy/.env says where sandboxes run: container-tool, the default, or kubernetes.
# ASF_CONTROL_PLANES there says how many control planes run: 1, the default, or up to 10 behind a proxy.
#
#   ASF_COMPOSE_FILES   further compose files, separated by colons (for example your own overrides)
set -eu

here=$(cd "$(dirname "$0")" && pwd)

setting() {
    [ ! -f "$here/.env" ] || sed -n "s/^$1=//p" "$here/.env" | tail -n 1
}

platform=$(setting ASF_SANDBOX_PLATFORM)
case ${platform:-container-tool} in
    container-tool) sandboxes=$here/compose.socket.yaml ;;
    kubernetes) sandboxes=$here/compose.kubernetes.yaml ;;
    *) echo "$0: ASF_SANDBOX_PLATFORM in $here/.env is '$platform', not container-tool or kubernetes" >&2; exit 2 ;;
esac

# From .env alone: a variable of the environment would count for one command and not for the next.
number=$(setting ASF_CONTROL_PLANES)
unset ASF_CONTROL_PLANES
case ${number:-1} in
    1) control_planes=$here/compose.single.yaml ;;
    [2-9] | 10) control_planes=$here/compose.replicas.yaml ;;
    *) echo "$0: ASF_CONTROL_PLANES in $here/.env is '$number', not a number from 1 to 10" >&2; exit 2 ;;
esac

files="-f $here/compose.yaml -f $here/compose.podman.yaml -f $control_planes -f $sandboxes"
old_ifs=$IFS
IFS=:
for extra in ${ASF_COMPOSE_FILES:-}; do
    files="$files -f $extra"
done
IFS=$old_ifs

# shellcheck disable=SC2086
exec podman-compose $files "$@"
