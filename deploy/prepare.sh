#!/bin/sh
# Gives each process of the deployment its own secrets and settings, in deploy/run/, from the keys and users that
# scripts/identities.sh made in .asf of the repository, and writes deploy/.env. Run it again after you change keys,
# users or the GitHub App, and then restart the processes that it concerns.
#
#   ASF_GITHUB_APP_KEY=/path/to/app.pem   copied for the control plane, if you use pull requests
#   ASF_SLACK_BOT_TOKEN=/path/to/file     the two tokens of the Slack app, copied for the control plane, if you use
#   ASF_SLACK_APP_TOKEN=/path/to/file     Slack; also set ASF_PUBLIC_URL in deploy/.env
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

# Where sandboxes run: what deploy/.env says, or the environment if there is no such line yet.
setting() {
    value=
    if [ -f deploy/.env ]; then
        value=$(sed -n "s/^$1=//p" deploy/.env | tail -n 1)
    fi
    printf '%s' "${value:-$2}"
}
platform=$(setting ASF_SANDBOX_PLATFORM "${ASF_SANDBOX_PLATFORM:-container-tool}")

case $platform in
    kubernetes)
        # Execution checks the isolation of each sandbox on the cluster, and deploy/kubernetes/check.sh each node.
        kubeconfig=$(setting ASF_HOST_KUBECONFIG "${ASF_HOST_KUBECONFIG:-}")
        [ -n "$kubeconfig" ] && [ -f "$kubeconfig" ] || fail "ASF_HOST_KUBECONFIG names no file; write it with \
deploy/kubernetes/kubeconfig.sh <file> and give its absolute path (README.md, \"Sandboxes on a cluster\")"
        registry=$(setting ASF_REGISTRY "${ASF_REGISTRY:-}")
        [ -n "$registry" ] || fail "ASF_REGISTRY is not set: the registry that deploy/build.sh --push put the images in"
        ;;
    container-tool)
    # The socket that deploy/.env names, or will name. Without it, Compose makes a directory in its place, execution never
    # gets healthy and "up" waits for it without end.
    socket=${ASF_CONTAINER_SOCKET:-${XDG_RUNTIME_DIR:-/run/user/$(id -u)}/asf/sandboxes.sock}
    if [ -f deploy/.env ]; then
        configured=$(sed -n 's/^ASF_CONTAINER_SOCKET=//p' deploy/.env | tail -n 1)
        socket=${configured:-$socket}
    fi
    [ -S "$socket" ] || fail "$socket is not a socket; enable the one for sandboxes first (README.md, \
\"Deploy with containers\"): systemctl --user enable --now asf-sandboxes.socket (if it is an empty directory, \
remove it before that)"

    # What a container of this socket gets is what a sandbox will get. Checked by trying, as Podman ignores a runtime that
    # a client asks for, and before anything is written. There is no setting to skip it.
    sandboxes() {
        podman --url "unix://$socket" "$@"
    }
    check=asf-isolation-check-$$
    remove_check() {
        sandboxes rm --force --time 0 "$check" > /dev/null 2>&1 || true
    }
    trap remove_check EXIT
    trap 'exit 1' INT TERM
    sandboxes run --detach --rm --name "$check" --network none --memory 64m --entrypoint sleep \
        docker.io/library/postgres:17-alpine 60 > /dev/null \
        || fail "no container starts through $socket; are runsc and asf-runsc installed in /usr/local/bin, and jq and ip? \
See README.md, \"Deploy with containers\""
    kernel=$(sandboxes exec "$check" cat /proc/sys/kernel/osrelease) || fail "cannot read the kernel of a container"
    host=$(sandboxes info --format '{{.Host.Kernel}}') || fail "cannot read the kernel of the host"
    [ -n "$kernel" ] && [ -n "$host" ] && [ "$kernel" != "$host" ] \
        || fail "containers of $socket have the kernel of the host, so sandboxes would not be isolated. Set \
ASF_CONTAINER_SOCKET in deploy/.env to that of asf-sandboxes.socket, and check that \
~/.config/asf/sandboxes.conf is deploy/containers/sandboxes.conf"
    # Behind asf-runsc the limits are its work, and a sandbox without them looks the same from inside.
    pid=$(sandboxes inspect --format '{{.State.Pid}}' "$check") || fail "cannot inspect a container"
    cgroup=$(sed -n 's/^0:://p' "/proc/$pid/cgroup")
    limit=$(cat "/sys/fs/cgroup$cgroup/memory.max" 2> /dev/null || true)
    [ "$limit" = 67108864 ] \
        || fail "a container of $socket does not have its memory limit (memory.max is '$limit'), so sandboxes would have none"
    remove_check
    trap - EXIT INT TERM
    ;;
    *) fail "ASF_SANDBOX_PLATFORM is '$platform', not container-tool or kubernetes" ;;
esac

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
if [ -n "${ASF_SLACK_BOT_TOKEN:-}${ASF_SLACK_APP_TOKEN:-}" ]; then
    [ -f "${ASF_SLACK_BOT_TOKEN:-}" ] || fail "ASF_SLACK_BOT_TOKEN must name the file with the bot token of the Slack app"
    [ -f "${ASF_SLACK_APP_TOKEN:-}" ] || fail "ASF_SLACK_APP_TOKEN must name the file with the app token of the Slack app"
    cp "$ASF_SLACK_BOT_TOKEN" "$secrets/control-plane/slack-bot-token"
    cp "$ASF_SLACK_APP_TOKEN" "$secrets/control-plane/slack-app-token"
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
if [ -n "${ASF_SLACK_BOT_TOKEN:-}" ] && ! grep -q '^ASF_SLACK_BOT_TOKEN_FILE=' "$run/env/control-plane.env"; then
    echo "ASF_SLACK_BOT_TOKEN_FILE=/run/asf/slack-bot-token" >> "$run/env/control-plane.env"
    echo "ASF_SLACK_APP_TOKEN_FILE=/run/asf/slack-app-token" >> "$run/env/control-plane.env"
fi

# Adds a setting to deploy/.env unless it has that line already: what an operator put there stays. Each is added by
# itself, as the file may hold only some, such as after a change of platform.
add() { # <name> <value> [<comment>]
    ! grep -q "^$1=" deploy/.env || return 0
    [ -z "${3:-}" ] || printf '# %s\n' "$3" >> deploy/.env
    printf '%s=%s\n' "$1" "$2" >> deploy/.env
}

[ -f deploy/.env ] || : > deploy/.env
# A file that somebody wrote by hand may not end its last line.
[ -z "$(tail -c 1 deploy/.env)" ] || echo >> deploy/.env
# The processes run as the user who owns the files, so that they can read keys that only that user may read.
add ASF_UID "$(id -u)"
add ASF_GID "$(id -g)"
add ASF_TAG "${ASF_TAG:-dev}"
if [ "$platform" = kubernetes ]; then
    add ASF_SANDBOX_PLATFORM kubernetes
    add ASF_HOST_KUBECONFIG "$kubeconfig" "The kubeconfig of the execution process (deploy/kubernetes/kubeconfig.sh)."
    add ASF_REGISTRY "$registry" "The registry of the images that sandboxes run."
else
    add ASF_CONTAINER_SOCKET "$socket" \
        "The socket of the Podman service for sandboxes: systemctl --user enable --now asf-sandboxes.socket"
    add ASF_SOCKET_GID "$(stat -c %g "$socket")" "The group that owns the socket, which the execution process joins to use it."
fi
add ASF_LOCAL_REPOSITORIES "" \
    "The directory with repositories that you gave as a path in config/repositories.yaml, as that file names it."

echo "Prepared $run. Put ANTHROPIC_API_KEY=... in $run/env/llm-gateway.env unless you sign in another way." >&2
