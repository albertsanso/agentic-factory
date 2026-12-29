#!/bin/sh
# Replaces all processes of the deployment by a new release, without losing or repeating the work under way.
#
#   deploy/upgrade.sh <tag> [--build]
#
# <tag> names the images asf/<process>:<tag>; --build makes them first from the jars that ./mvnw package built (see
# build.sh), while the old release works. ASF_UPGRADE_WAIT (seconds, 240) is how long to wait for the workflows: long
# enough for one that a lost control plane left open to be taken over by another one.
#
# 1. Build or find the new images. 2. Stop the agent workers, which finish their runs first. 3. Wait until no
# workflow is open. 4. Stop the control plane and count again; if one was opened meanwhile, start the old control
# plane again and go back to 3, three times at most. 5. Replace the control plane, both gateways and execution.
# 6. Start the new agent workers.
#
# With several control planes (ASF_CONTROL_PLANES in deploy/.env), all of them stop before the first new one starts, as
# two releases do not run side by side. Their proxy keeps running and answers 503 meanwhile.
#
# Up to step 4 a failure leaves the old release running. From step 5 on the database may have been migrated, so
# there is no way back by itself: read the notes of the release.
set -eu

here=$(cd "$(dirname "$0")" && pwd)
cd "$here/.."
tool=podman
compose="$here/compose.sh"
wait_seconds=${ASF_UPGRADE_WAIT:-240}
project=${COMPOSE_PROJECT_NAME:-asf}

# The containers of this deployment that run a service, as the container tool lists them: ps flags, then the format.
containers_of() {
    service=$1
    shift
    $tool ps "$@" --filter "label=com.docker.compose.project=$project" \
        --filter "label=com.docker.compose.service=$service"
}

fail() {
    echo "$0: $1" >&2
    exit 1
}

[ $# -ge 1 ] || fail "usage: deploy/upgrade.sh <tag> [--build]"
new=$1
build=no
[ "${2:-}" = --build ] && build=yes

old=dev
control_planes=1
proxy=
if [ -f deploy/.env ]; then
    old=$(sed -n 's/^ASF_TAG=//p' deploy/.env | tail -n 1)
    old=${old:-dev}
    # compose.sh refuses what is not a number.
    control_planes=$(sed -n 's/^ASF_CONTROL_PLANES=//p' deploy/.env | tail -n 1)
    control_planes=${control_planes:-1}
fi
[ "$control_planes" = 1 ] || proxy=control-plane-proxy

# Whether the containers of this service are running and, if they have a health check, healthy: all control planes, and
# at least one of any other service.
ready() {
    status=$(containers_of "$1" --format '{{.Status}}')
    [ -n "$status" ] && ! echo "$status" | grep -qv "(healthy)" || return 1
    [ "$1" != control-plane ] || [ "$(echo "$status" | wc -l)" -ge "$control_planes" ]
}

await_ready() {
    for service in "$@"; do
        waited=0
        until ready "$service"; do
            waited=$((waited + 2))
            [ $waited -le 300 ] || fail "$service is not ready after 5 minutes; see its log, and the notes of the release"
            sleep 2
        done
    done
}

# Fails unless every container of the service runs the new image.
await_image() {
    for container in $(containers_of "$1" -a --format '{{.Image}}'); do
        case $container in
            *"/asf/$1:$new" | "asf/$1:$new") ;;
            *) fail "$1 does not run asf/$1:$new but $container; see the notes of the release" ;;
        esac
    done
}

postgres() {
    $tool exec "$(containers_of postgres --format '{{.Names}}' | head -n 1)" \
        psql -U asf -d asf -tA -c "$1"
}

open_workflows() {
    postgres "select count(*) from dbos.workflow_status where status in ('PENDING', 'ENQUEUED')"
}

describe_open() {
    postgres "select workflow_uuid || ' ' || name || ' ' || status from dbos.workflow_status where status in ('PENDING', 'ENQUEUED')"
}

# Waits for the number of open workflows to be 0, up to $wait_seconds. Returns 1 if it is not.
await_no_workflows() {
    waited=0
    while [ "$(open_workflows)" != 0 ]; do
        [ $waited -lt "$wait_seconds" ] || return 1
        sleep 2
        waited=$((waited + 2))
    done
}

workers=$(containers_of agent-worker -a --format '{{.Names}}' | wc -l)
[ "$workers" -ge 1 ] || workers=1

start_old_workers() {
    ASF_TAG=$old $compose up -d --scale "agent-worker=$workers" agent-worker >/dev/null
}

# 1
if [ "$build" = yes ]; then
    ASF_TAG=$new deploy/build.sh
fi
for process in control-plane llm-gateway tool-gateway execution agent-worker scanner; do
    $tool image exists "asf/$process:$new" 2>/dev/null || $tool image inspect "asf/$process:$new" >/dev/null 2>&1 \
        || fail "the image asf/$process:$new does not exist; build it, or pass --build"
done

# 2
echo "Stopping the agent workers; they finish their runs first." >&2
$compose stop agent-worker >/dev/null

# 3 and 4
round=1
while true; do
    if ! await_no_workflows; then
        echo "A workflow stays open after $wait_seconds seconds:" >&2
        describe_open >&2
        # The control plane is still the old one, and it goes on with the workflow.
        start_old_workers
        fail "no upgrade: the old release ($old) runs on. Try again when the workflow ends."
    fi
    echo "Stopping the control plane." >&2
    $compose stop control-plane >/dev/null
    if [ "$(open_workflows)" = 0 ]; then
        break
    fi
    # A decision of a person opened a workflow just before it stopped: the old control plane finishes it.
    echo "A workflow was opened while the control plane stopped; the old release finishes it." >&2
    ASF_TAG=$old $compose start control-plane >/dev/null
    await_ready control-plane
    round=$((round + 1))
    if [ $round -gt 3 ]; then
        start_old_workers
        fail "no upgrade: workflows keep opening ($(describe_open | wc -l) now). The old release ($old) runs on."
    fi
done

# 5. The containers are removed, not only stopped, whatever the container tool does to replace them: podman-compose
# neither replaces a container whose image changed, nor removes one that others depend on. Sandboxes are not
# among them, and the database is not touched.
echo "Replacing the control plane, the gateways and execution by $new." >&2
for service in agent-worker tool-gateway llm-gateway execution control-plane; do
    for container in $(containers_of "$service" -a --format '{{.Names}}'); do
        $tool rm -f "$container" >/dev/null
    done
done
# The proxy is named only if it does not run yet: podman-compose replaces every service that it is told to start once
# anything in its files or settings changed, as the tag did.
missing_proxy=$proxy
[ -z "$(containers_of control-plane-proxy --format '{{.Names}}')" ] || missing_proxy=
# shellcheck disable=SC2086
ASF_TAG=$new $compose up -d --no-deps $missing_proxy control-plane llm-gateway execution tool-gateway >/dev/null
# shellcheck disable=SC2086
await_ready control-plane $proxy llm-gateway execution tool-gateway
for service in control-plane llm-gateway execution tool-gateway; do
    await_image "$service"
done

# 6
echo "Starting the agent workers." >&2
ASF_TAG=$new $compose up -d --no-deps --scale "agent-worker=$workers" agent-worker >/dev/null
await_ready agent-worker
await_image agent-worker

# What a later "up" uses.
if [ -f deploy/.env ] && grep -q '^ASF_TAG=' deploy/.env; then
    sed -i "s/^ASF_TAG=.*/ASF_TAG=$new/" deploy/.env
else
    echo "ASF_TAG=$new" >> deploy/.env
fi
echo "Upgraded from $old to $new." >&2
