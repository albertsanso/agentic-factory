#!/bin/sh
# Gives each process of the deployment its own secrets and settings, in deploy/run/, from the keys and users that
# scripts/identities.sh made in .asf of the repository, and writes deploy/.env. Run it again after you change keys,
# users or the GitHub App, and then restart the processes that it concerns.
#
#   ASF_GITHUB_APP_KEY=/path/to/app.pem   copied for the control plane, if you use pull requests
set -eu

cd "$(dirname "$0")/.."
umask 077

fail() {
    echo "$0: $1" >&2
    exit 1
}

source=${ASF_IDENTITIES_DIR:-.asf}
[ -d "$source/keys" ] || fail "$source/keys is missing; run scripts/identities.sh init and add a user first"
[ -f "$source/users.yaml" ] || fail "$source/users.yaml is missing; run scripts/identities.sh init first"

# The socket that deploy/.env names, or will name. Without it, Compose makes a directory in its place, execution never
# gets healthy and "up" waits for it without end.
socket=${XDG_RUNTIME_DIR:-/run/user/$(id -u)}/podman/podman.sock
if [ -f deploy/.env ]; then
    configured=$(sed -n 's/^ASF_CONTAINER_SOCKET=//p' deploy/.env | tail -n 1)
    socket=${configured:-$socket}
fi
[ -S "$socket" ] || fail "$socket is not a socket; start the one of Podman first: \
systemctl --user enable --now podman.socket (if it is an empty directory, remove it before that)"

run=deploy/run
secrets=$run/secrets

# The public keys that a process needs to check its callers, the same as its rules name.
publics() {
    case $1 in
        control-plane) echo "agent-worker tool-gateway llm-gateway" ;;
        llm-gateway) echo "agent-worker" ;;
        execution) echo "control-plane tool-gateway" ;;
        *) echo "" ;;
    esac
}

rm -rf "$secrets"
for service in control-plane llm-gateway tool-gateway execution agent-worker; do
    dir=$secrets/$service
    mkdir -p "$dir/public-keys"
    # Execution signs nothing; the others sign with their own key only.
    if [ "$service" != execution ]; then
        [ -f "$source/keys/$service.key" ] || fail "$source/keys/$service.key is missing; run scripts/identities.sh init"
        cp "$source/keys/$service.key" "$dir/$service.key"
    fi
    for caller in $(publics "$service"); do
        [ -f "$source/public-keys/$caller.pub" ] || fail "$source/public-keys/$caller.pub is missing"
        cp "$source/public-keys/$caller.pub" "$dir/public-keys/$caller.pub"
    done
done
cp "$source/users.yaml" "$secrets/control-plane/users.yaml"
if [ -n "${ASF_GITHUB_APP_KEY:-}" ]; then
    [ -f "$ASF_GITHUB_APP_KEY" ] || fail "$ASF_GITHUB_APP_KEY is missing"
    cp "$ASF_GITHUB_APP_KEY" "$secrets/control-plane/github-app.pem"
fi

# The credentials of external tool servers, one file for each server: the tool gateway only.
mkdir -p "$secrets/tool-gateway/tool-credentials"
if [ -d "$source/tool-credentials" ]; then
    for credential in "$source"/tool-credentials/*; do
        [ -f "$credential" ] || continue
        cp "$credential" "$secrets/tool-gateway/tool-credentials/"
    done
fi

# Settings that only one process needs. What an operator put in them stays.
mkdir -p "$run/env" "$run/empty"
for file in postgres control-plane llm-gateway; do
    [ -f "$run/env/$file.env" ] || : > "$run/env/$file.env"
done
if ! grep -q '^POSTGRES_PASSWORD=' "$run/env/postgres.env"; then
    password=$(openssl rand -hex 24)
    echo "POSTGRES_PASSWORD=$password" >> "$run/env/postgres.env"
    echo "ASF_DB_PASSWORD=$password" >> "$run/env/control-plane.env"
fi
if [ -n "${ASF_GITHUB_APP_KEY:-}" ] && ! grep -q '^ASF_GITHUB_APP_KEY_FILE=' "$run/env/control-plane.env"; then
    echo "ASF_GITHUB_APP_KEY_FILE=/run/asf/github-app.pem" >> "$run/env/control-plane.env"
fi

# The processes run as the user who owns the files, so that they can read keys that only that user may read.
socket_gid=$(stat -c %g "$socket")
if [ ! -f deploy/.env ]; then
    cat > deploy/.env <<ENV
ASF_UID=$(id -u)
ASF_GID=$(id -g)
ASF_TAG=dev
# The socket of rootless Podman: systemctl --user enable --now podman.socket
ASF_CONTAINER_SOCKET=$socket
# The group that owns the socket, which the execution process joins to use it.
ASF_SOCKET_GID=$socket_gid
# The directory with repositories that you gave as a path in config/repositories.yaml, as that file names it.
ASF_LOCAL_REPOSITORIES=
ENV
fi

echo "Prepared $run. Put ANTHROPIC_API_KEY=... in $run/env/llm-gateway.env unless you sign in another way." >&2
