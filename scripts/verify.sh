#!/usr/bin/env bash
# Builds and tests the factory in the same parts as CI (.github/workflows/build.yml), which calls this script.
#
#   scripts/verify.sh all              every part that CI runs for a change, side by side
#   scripts/verify.sh <part>           one part, in this checkout
#   scripts/verify.sh all RecoveryIT   what is named, one after the other
#   scripts/verify.sh --list           the parts of "all", as JSON
#
# The parts of "all" are "modules" (every test outside the end-to-end tests, and the unit tests of their helpers),
# one for each of the longest end-to-end tests, and "other-e2e" (every other one, so that a new class runs there
# without being named). RecoveryIT and UpgradeIT are not in "all": name them. Each runs alone on the machine.
#
# "all" builds each part in its own copy of the checkout, target/verify/<part>, where its logs and reports stay;
# its output is in target/verify/<part>.log. ASF_VERIFY_JOBS sets how many parts run at once; by default one for
# every 4 GB of free memory, at most all of them.
set -euo pipefail

# The longest end-to-end tests, one part each.
long_tests=(DeliveryIT ContainmentIT)
# In the order in which "all" starts them: the longest first.
parts=(other-e2e "${long_tests[@]}" modules)
tests=asf-e2e-tests/src/test/java/dev/asf/e2e

root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"

usage() {
    echo "Usage: scripts/verify.sh [all|$(IFS='|'; echo "${parts[*]}")|RecoveryIT|UpgradeIT]..." >&2
    exit 2
}

fail() {
    echo "$1" >&2
    exit 1
}

is_part() {
    local part
    for part in all "${parts[@]}" RecoveryIT UpgradeIT; do
        [ "$1" = "$part" ] && return
    done
    return 1
}

# The classes of "other-e2e".
other_tests() {
    local excluded
    excluded=$(printf '%s\n' "${long_tests[@]}")
    # -Dit.test overrides the exclusions of the POM, so what they leave out is left out here too: RecoveryIT and
    # UpgradeIT run at night, and *SmokeIT calls the real, billed API.
    find "$tests" -name '*IT.java' ! -name RecoveryIT.java ! -name UpgradeIT.java ! -name '*SmokeIT.java' \
        -exec basename {} .java \; | grep -vxF "$excluded" | sort | paste -sd, -
}

# Runs one part in the current directory.
build() {
    local part=$1 goals=(clean verify) classes profiles=()
    # A runner of CI is new, and has built already while it downloaded the dependencies.
    [ "${CI:-}" != true ] || goals=(verify)
    if [ "$part" = modules ]; then
        ./mvnw -B -ntp "${goals[@]}" '-Dasf.exclude.e2e=**/*IT.java'
        return
    fi
    classes=$part
    case $part in
        other-e2e) classes=$(other_tests) ;;
        RecoveryIT) profiles=(-Precovery) ;;
        # As the nightly workflow does: ScannerIT checks the image of the scanners, which the deployment has.
        UpgradeIT) profiles=(-Pupgrade,scanner) classes=UpgradeIT,ScannerIT ;;
    esac
    echo "Running $classes"
    # No unit test has the name "none": the part "modules" runs them.
    ./mvnw -B -ntp "${goals[@]}" "${profiles[@]}" -pl asf-e2e-tests -am -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false \
        "-Dit.test=$classes" -Dfailsafe.failIfNoSpecifiedTests=false
}

# RecoveryIT removes every sandbox created since it started, and UpgradeIT starts a whole deployment: they take the
# lock of the machine alone, and everything else shares it. Without flock nothing checks this.
lock() {
    command -v flock > /dev/null || return 0
    exec 9> "${XDG_RUNTIME_DIR:-/tmp}/asf-verify-$(id -u).lock"
    if ! flock "$1" --nonblock 9; then
        echo "Waiting for another run of scripts/verify.sh on this machine"
        flock "$1" 9
    fi
}

unlock() {
    command -v flock > /dev/null || return 0
    exec 9>&-
}

pids=()
service_pid=
socket_directory=

# Stops what this script started, and nothing else.
stop() {
    local pid
    for pid in "${pids[@]}"; do
        # The whole process group of a part, so that Maven and the processes of its tests end too.
        kill -TERM -- "-$pid" 2> /dev/null || true
    done
    if [ -n "$service_pid" ]; then
        kill "$service_pid" 2> /dev/null || true
    fi
    if [ -n "$socket_directory" ]; then
        rm -rf "$socket_directory"
    fi
}

container_tool() {
    if [ -n "${ASF_CONTAINER_CLI:-}" ]; then
        command -v "$ASF_CONTAINER_CLI" > /dev/null || fail "ASF_CONTAINER_CLI names '$ASF_CONTAINER_CLI', which is not installed"
    elif command -v docker > /dev/null; then
        ASF_CONTAINER_CLI=docker
    elif command -v podman > /dev/null; then
        ASF_CONTAINER_CLI=podman
    else
        fail "Neither docker nor podman is installed"
    fi
    export ASF_CONTAINER_CLI
}

# Testcontainers needs a socket, which Podman does not have by itself. Its podman.socket stops the service after 5
# idle seconds, so a service without an idle timeout runs for as long as this script, unless DOCKER_HOST names one.
podman_socket() {
    [ "$ASF_CONTAINER_CLI" = podman ] || return 0
    export TESTCONTAINERS_RYUK_DISABLED="${TESTCONTAINERS_RYUK_DISABLED:-true}"
    [ -z "${DOCKER_HOST:-}" ] || return 0
    socket_directory=$(mktemp -d "${XDG_RUNTIME_DIR:-/tmp}/asf-verify.XXXXXX")
    podman system service --time=0 "unix://$socket_directory/podman.sock" 9>&- &
    service_pid=$!
    local attempt
    for attempt in $(seq 50); do
        [ ! -S "$socket_directory/podman.sock" ] || break
        sleep 0.2
    done
    [ -S "$socket_directory/podman.sock" ] || fail "The Podman service did not start"
    export DOCKER_HOST="unix://$socket_directory/podman.sock"
}

# The files of the checkout as they are now, with what is not committed, without what Git ignores.
copy_checkout() {
    rm -rf "$1"
    mkdir -p "$1"
    git ls-files -z --cached --others --exclude-standard |
        while IFS= read -r -d '' file; do
            # A file that was deleted and is still in the index.
            if [ -e "$file" ] || [ -L "$file" ]; then printf '%s\0' "$file"; fi
        done |
        tar --null --files-from=- -cf - |
        tar -C "$1" -xf -
}

jobs_at_once() {
    local jobs=${ASF_VERIFY_JOBS:-} available
    if [ -z "$jobs" ]; then
        jobs=${#parts[@]}
        if [ -r /proc/meminfo ]; then
            available=$(awk '/^MemAvailable:/ { print int($2 / 1024 / 1024 / 4) }' /proc/meminfo)
            [ "$available" -ge "$jobs" ] || jobs=$available
        fi
        [ "$jobs" -ge 1 ] || jobs=1
    fi
    [[ $jobs =~ ^[1-9][0-9]*$ ]] || fail "ASF_VERIFY_JOBS must be a positive number, not '$jobs'"
    echo "$jobs"
}

duration() {
    printf '%dm%02ds' $(($1 / 60)) $(($1 % 60))
}

all() {
    local jobs started=$SECONDS running=0 failed=() part pid done_pid status
    local -A part_of=() started_at=()
    jobs=$(jobs_at_once)
    local waiting=("${parts[@]}")
    echo "Running ${#parts[@]} parts, $jobs at once"
    mkdir -p target/verify
    # Copied before anything runs, so that all parts test the same files.
    for part in "${parts[@]}"; do
        copy_checkout "target/verify/$part"
    done
    # Each part gets a process group of its own, which stop() ends.
    set -m
    while [ ${#waiting[@]} -gt 0 ] || [ "$running" -gt 0 ]; do
        while [ ${#waiting[@]} -gt 0 ] && [ "$running" -lt "$jobs" ]; do
            part=${waiting[0]}
            waiting=("${waiting[@]:1}")
            (cd "target/verify/$part" && build "$part") > "target/verify/$part.log" 2>&1 < /dev/null 9>&- &
            pid=$!
            pids+=("$pid")
            part_of[$pid]=$part
            started_at[$pid]=$SECONDS
            running=$((running + 1))
            echo "$part: started, see target/verify/$part.log"
        done
        status=0
        done_pid=
        # The Podman service is a child too, so the parts are named.
        wait -n -p done_pid "${!part_of[@]}" || status=$?
        part=${part_of[$done_pid]}
        unset "part_of[$done_pid]"
        running=$((running - 1))
        if [ "$status" = 0 ]; then
            echo "$part: passed in $(duration $((SECONDS - started_at[$done_pid])))"
        else
            failed+=("$part")
            echo "$part: FAILED after $(duration $((SECONDS - started_at[$done_pid])))"
        fi
    done
    set +m
    pids=()
    echo "All parts took $(duration $((SECONDS - started)))"
    if [ ${#failed[@]} -gt 0 ]; then
        echo "Failed: ${failed[*]}" >&2
        return 1
    fi
}

if [ "${1:-}" = --list ]; then
    printf '["%s"' "${parts[0]}"
    printf ',"%s"' "${parts[@]:1}"
    printf ']\n'
    exit
fi

[ $# -gt 0 ] || usage
for argument in "$@"; do
    is_part "$argument" || usage
done
# A name without a class would test nothing and pass.
for name in "${long_tests[@]}" RecoveryIT UpgradeIT; do
    [ -f "$tests/$name.java" ] || fail "There is no $tests/$name.java"
done

trap stop EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
container_tool
podman_socket

for argument in "$@"; do
    case $argument in
        RecoveryIT | UpgradeIT) lock --exclusive ;;
        *) lock --shared ;;
    esac
    if [ "$argument" = all ]; then
        all
    else
        build "$argument"
    fi
    unlock
done
