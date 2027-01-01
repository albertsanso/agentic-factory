#!/usr/bin/env bash
# Builds and tests the factory in the same parts as CI (.github/workflows/build.yml), which calls this script.
#
#   scripts/verify.sh all              every part that CI runs for a change, side by side
#   scripts/verify.sh <part>           one part, in this checkout
#   scripts/verify.sh <part>-1of3      a third of the test methods of a part with end-to-end tests
#   scripts/verify.sh all RecoveryIT   what is named, one after the other
#   scripts/verify.sh --list           the jobs of CI, as JSON: the parts of "all", the longest one in shards
#
# The parts of "all" are "modules" (every test outside the end-to-end tests, and the unit tests of their helpers),
# one for each of the longest end-to-end tests, and "other-e2e" (every other one, so that a new class runs there
# without being named), "portal": everything about the web portal, which needs Node, and "isolation": the tests of the
# boundary of sandboxes (SandboxIT, SandboxEgressIT, SandboxPreviewIT, ContainmentIT) with sandboxes that have a kernel of their own.
# That one needs gVisor (scripts/install-runsc.sh); without it "all" leaves it out and says so. "cluster": sandboxes
# on a kind cluster that it makes and removes (scripts/cluster.sh), with their contract tests and ClusterIT; "all"
# leaves it out in the same way where the cluster cannot be made. RecoveryIT and UpgradeIT are not in "all": name
# them. Each runs alone on the machine.
#
# "all" also splits the parts with end-to-end tests into shards of test methods (-Dasf.shard, see ShardFilter), so
# that the tests of one class run side by side. It builds once, in target/verify/build, and runs each shard in its own
# copy of that, target/verify/<shard>, where its logs and reports stay; its output is in target/verify/<shard>.log.
# ASF_VERIFY_JOBS sets how many shards run at once; by default one for every 3 GB of free memory, and no more than
# one for every two processors. With less the machine swaps, and containers then take too long to start.
set -euo pipefail

# The longest end-to-end tests, one part each.
long_tests=(DeliveryIT ContainmentIT)
parts=(other-e2e "${long_tests[@]}" modules portal isolation cluster)
# The shards that "all" runs, as <part>:<count>, the longest first. "modules" holds most unit tests, which Maven runs
# module by module side by side.
shards=(modules:1 other-e2e:5 DeliveryIT:5 ContainmentIT:2 portal:1 isolation:1 cluster:1)
# The jobs of CI, written the same way. A runner takes one shard, and each starts the factory again for every class,
# so most parts stay whole. Add one when a job comes near the time limit in build.yml.
ci_shards=(other-e2e:6 DeliveryIT:1 ContainmentIT:1 modules:1 portal:1 isolation:1 cluster:1)
tests=asf-e2e-tests/src/test/java/dev/asf/e2e

root=$(cd "$(dirname "$0")/.." && pwd)
cd "$root"

usage() {
    echo "Usage: scripts/verify.sh [all|$(IFS='|'; echo "${parts[*]}")|RecoveryIT|UpgradeIT]..." >&2
    echo "A part with end-to-end tests can be followed by a shard, such as other-e2e-1of3" >&2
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
    is_shard "$1"
}

# A share of the test methods of one part, such as other-e2e-1of3. Only the end-to-end tests can be split.
is_shard() {
    local part
    [[ $1 =~ ^(.+)-([1-9][0-9]*)of([1-9][0-9]*)$ ]] || return 1
    [ "${BASH_REMATCH[2]}" -le "${BASH_REMATCH[3]}" ] || return 1
    for part in other-e2e "${long_tests[@]}"; do
        [ "${BASH_REMATCH[1]}" = "$part" ] && return
    done
    return 1
}

# The names of the jobs of CI, one per line.
ci_jobs() {
    local entry count number
    for entry in "${ci_shards[@]}"; do
        count=${entry#*:}
        for number in $(seq "$count"); do
            if [ "$count" = 1 ]; then echo "${entry%:*}"; else echo "${entry%:*}-${number}of$count"; fi
        done
    done
}

# The classes of "other-e2e".
other_tests() {
    local excluded
    excluded=$(printf '%s\n' "${long_tests[@]}")
    # -Dit.test overrides the exclusions of the POM, so what they leave out is left out here too: RecoveryIT and
    # UpgradeIT run at night, PortalIT is a part of its own, and *SmokeIT calls the real, billed API.
    find "$tests" -name '*IT.java' ! -name RecoveryIT.java ! -name UpgradeIT.java ! -name PortalIT.java ! -name ClusterIT.java ! -name '*SmokeIT.java' \
        -exec basename {} .java \; | grep -vxF "$excluded" | sort | paste -sd, -
}

# The oldest Node that the portal is built with; portal/package.json names the same.
node_version=22.22.0

node_missing() {
    if ! command -v node > /dev/null || ! command -v npm > /dev/null; then
        echo "The part \"portal\" needs Node $node_version or later, with npm, and it is not installed"
    elif [ "$(printf '%s\n' "$node_version" "$(node -p process.versions.node)" | sort -V | head -n 1)" != "$node_version" ]; then
        echo "The part \"portal\" needs Node $node_version or later, and $(node --version) is installed"
    fi
}

# Installs what the lock file names, checks and tests the portal, and builds it for PortalIT.
build_portal() (
    missing=$(node_missing)
    [ -z "$missing" ] || fail "$missing"
    cd portal &&
        npm ci --ignore-scripts --no-audit --no-fund &&
        npm run typecheck &&
        npm run lint &&
        npm test &&
        npm run build
)

# The runtime that isolates: that of Docker, or for rootless Podman the wrapper around it (deploy/asf-runsc).
isolation_runtime() {
    if [ -n "${ASF_SANDBOX_RUNTIME:-}" ]; then
        echo "$ASF_SANDBOX_RUNTIME"
    elif [ "$ASF_CONTAINER_CLI" = podman ]; then
        echo asf-runsc
    else
        echo runsc
    fi
}

# Whether a container starts with that runtime, which is all that says that it is there.
isolation_missing() {
    "$ASF_CONTAINER_CLI" run --rm --runtime "$(isolation_runtime)" --network none --entrypoint true \
        docker.io/library/maven:3-eclipse-temurin-25 > /dev/null 2>&1 \
        || echo "The part \"isolation\" needs gVisor: $ASF_CONTAINER_CLI starts no container with the runtime" \
            "\"$(isolation_runtime)\" (scripts/install-runsc.sh, README.md)"
}

# Why the cluster of the tests cannot be made here, or nothing.
cluster_missing() {
    local reason
    reason=$(scripts/cluster.sh check 2>&1) || echo "The part \"cluster\" cannot run here: $reason"
}

# The tests of sandboxes on a cluster, which is made for them and removed after them.
test_cluster() (
    local goals=("$@") status=0
    # kind keeps its nodes in the usual store of Podman, not in the one in memory, and the tests use the same one.
    unset CONTAINERS_STORAGE_CONF
    scripts/cluster.sh up || return
    # Before the tests, which stop a node.
    scripts/cluster.sh nodes || status=$?
    ./mvnw -B -ntp "${goals[@]}" -Pcluster -pl asf-execution/asf-execution-adapter-kubernetes,asf-e2e-tests -am \
        -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false \
        '-Dit.test=KubernetesSandbox*IT,KubernetesPreviewIT,ClusterIT' -Dfailsafe.failIfNoSpecifiedTests=false || status=$?
    scripts/cluster.sh down || status=$?
    return "$status"
)

# Runs one part, or one shard of it given as <number>/<count>, in the current directory.
build() {
    local part=$1 shard=${2:-} goals=(clean verify) classes options=()
    # A runner of CI is new, and has built already while it downloaded the dependencies; "all" runs each shard in a
    # copy of a fresh build.
    if [ "${CI:-}" = true ] || [ -n "${fresh_build:-}" ]; then goals=(verify); fi
    [ -z "$shard" ] || options=("-Dasf.shard=$shard")
    if [ "$part" = modules ]; then
        # Side by side only here: on a runner of CI there is little to gain and the log is harder to read.
        [ -z "$shard" ] || options=(-T 2)
        ./mvnw -B -ntp "${goals[@]}" "${options[@]}" '-Dasf.exclude.e2e=**/*IT.java'
        return
    fi
    classes=$part
    local modules=asf-e2e-tests
    case $part in
        other-e2e) classes=$(other_tests) ;;
        RecoveryIT) options=(-Precovery) ;;
        cluster)
            local missing
            missing=$(cluster_missing)
            [ -z "$missing" ] || fail "$missing"
            test_cluster "${goals[@]}"
            return
            ;;
        # Only this part isolates: the variable makes every test that starts sandboxes do so.
        isolation)
            local missing
            missing=$(isolation_missing)
            [ -z "$missing" ] || fail "$missing"
            ASF_SANDBOX_RUNTIME=$(isolation_runtime)
            export ASF_SANDBOX_RUNTIME
            modules=asf-execution/asf-execution-adapter-docker,asf-e2e-tests
            classes=SandboxIT,SandboxEgressIT,SandboxPreviewIT,ContainmentIT
            ;;
        # As the nightly workflow does: ScannerIT checks the image of the scanners, which the deployment has.
        portal)
            build_portal || return
            options=(-Pportal) classes=PortalIT
            ;;
        UpgradeIT) options=(-Pupgrade,scanner) classes=UpgradeIT,ScannerIT ;;
    esac
    echo "Running $classes"
    # No unit test has the name "none": the part "modules" runs them.
    ./mvnw -B -ntp "${goals[@]}" "${options[@]}" -pl "$modules" -am -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false \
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
store_directory=

# Stops what this script started, and nothing else.
stop() {
    local pid
    for pid in "${pids[@]}"; do
        # The whole process group of a part, so that Maven and the processes of its tests end too.
        kill -TERM -- "-$pid" 2> /dev/null || true
        wait "$pid" 2> /dev/null || true
    done
    if [ -n "$service_pid" ]; then
        kill "$service_pid" 2> /dev/null || true
        wait "$service_pid" 2> /dev/null || true
    fi
    remove_store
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

# The images that the tests use, which the store in memory reads from the usual one.
test_images=(docker.io/library/postgres:17-alpine docker.io/library/maven:3-eclipse-temurin-25)

# Gives Podman a store of its own in memory, where many containers at once do not wait for the disk: it is several
# times as fast, and nothing else on the machine sees these containers. Images are read from the usual store, and
# what the tests build or write stays in memory until the script ends. Without a tmpfs the usual store is used.
memory_store() {
    [ -z "${CONTAINERS_STORAGE_CONF:-}" ] || return 0
    local directory images image
    for directory in /tmp /dev/shm; do
        [ "$(stat -f -c %T "$directory" 2> /dev/null)" != tmpfs ] || break
        directory=
    done
    [ -n "$directory" ] || return 0
    for image in "${test_images[@]}"; do
        podman image exists "$image" || podman pull -q "$image" > /dev/null || fail "Could not download $image"
    done
    images=$(podman info --format '{{.Store.GraphRoot}}')
    store_directory=$(mktemp -d "$directory/asf-verify.XXXXXX")
    printf '[storage]\ndriver = "overlay"\ngraphroot = "%s/root"\nrunroot = "%s/run"\n[storage.options]\nadditionalimagestores = ["%s"]\n' \
        "$store_directory" "$store_directory" "$images" > "$store_directory/storage.conf"
    export CONTAINERS_STORAGE_CONF="$store_directory/storage.conf"
}

# Removes the containers that the tests left and the store itself; only ever the one that memory_store made.
remove_store() {
    [ -n "$store_directory" ] || return 0
    podman rm --all --force --time 0 > /dev/null 2>&1 || true
    unset CONTAINERS_STORAGE_CONF
    # The files of the containers belong to users that only this namespace may remove.
    podman unshare rm -rf "$store_directory" || echo "Could not remove $store_directory" >&2
}

# Testcontainers needs a socket, which Podman does not have by itself, so a service runs for as long as this script.
# Not the one that DOCKER_HOST may name: podman.socket stops after 5 idle seconds, and its containers log to journald,
# which drops messages when many containers run at once; the tests then wait for lines that never come.
podman_service() {
    [ "$ASF_CONTAINER_CLI" = podman ] || return 0
    export TESTCONTAINERS_RYUK_DISABLED="${TESTCONTAINERS_RYUK_DISABLED:-true}"
    socket_directory=$(mktemp -d "${XDG_RUNTIME_DIR:-/tmp}/asf-verify.XXXXXX")
    # For the service and for the sandboxes, which the tests create with the command line.
    printf '[containers]\nlog_driver = "k8s-file"\n[engine]\nevents_logger = "file"\n' > "$socket_directory/containers.conf"
    export CONTAINERS_CONF_OVERRIDE="${CONTAINERS_CONF_OVERRIDE:-$socket_directory/containers.conf}"
    # UpgradeIT builds the images of a whole deployment, which is too much to keep in memory.
    [[ " $* " == *" UpgradeIT "* ]] || memory_store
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
    local most=$1 jobs=${ASF_VERIFY_JOBS:-} available processors
    if [ -z "$jobs" ]; then
        jobs=$most
        processors=$(getconf _NPROCESSORS_ONLN)
        [ $((processors / 2)) -ge "$jobs" ] || jobs=$((processors / 2))
        if [ -r /proc/meminfo ]; then
            available=$(awk '/^MemAvailable:/ { print int($2 / 1024 / 1024 / 3) }' /proc/meminfo)
            [ "$available" -ge "$jobs" ] || jobs=$available
        fi
        [ "$jobs" -ge 1 ] || jobs=1
    fi
    [[ $jobs =~ ^[1-9][0-9]*$ ]] || fail "ASF_VERIFY_JOBS must be a positive number, not '$jobs'"
    echo "$jobs"
}

# Runs one shard in its copy, with its own ports, below the range that the system hands out by itself. Many processes of the end-to-end tests run at once, so each JVM gets a small heap, a
# collector without threads of its own and only the quick compiler, which also lets it start sooner.
run_shard() {
    local part=$1 shard=$2 directory=$3 first=$((20000 + $4 * 500))
    cd "$directory"
    fresh_build=true
    export ASF_E2E_PORTS="$first-$((first + 499))"
    if [ "$part" != modules ]; then
        export JDK_JAVA_OPTIONS="-XX:+UseSerialGC -XX:TieredStopAtLevel=1 -Xmx512m ${JDK_JAVA_OPTIONS:-}"
    fi
    build "$part" "$shard"
}

duration() {
    printf '%dm%02ds' $(($1 / 60)) $(($1 % 60))
}

all() {
    local missing jobs started=$SECONDS running=0 index=0 failed=() waiting=() entry part count number name pid done_pid status
    local -A name_of=() started_at=()
    for entry in "${shards[@]}"; do
        part=${entry%:*}
        count=${entry#*:}
        if [ "$part" = isolation ]; then
            missing=$(isolation_missing)
            # Never left out in silence.
            [ -z "$missing" ] || { echo "Left out: $missing"; continue; }
        fi
        if [ "$part" = cluster ]; then
            missing=$(cluster_missing)
            [ -z "$missing" ] || { echo "Left out: $missing"; continue; }
        fi
        for number in $(seq "$count"); do
            waiting+=("$part $number/$count")
        done
    done
    jobs=$(jobs_at_once ${#waiting[@]})

    echo "Building, then running ${#waiting[@]} shards, $jobs at once"
    # Never left out in silence: without Node that part fails, and the others still run.
    node_missing
    mkdir -p target/verify
    # Removes what an earlier run left, also shards that are no longer run.
    find target/verify -mindepth 1 -maxdepth 1 -exec rm -rf {} +
    # One copy, built before anything runs, so that all shards test the same files.
    copy_checkout target/verify/build
    (cd target/verify/build && ./mvnw -B -ntp -T 1C package -Dmaven.test.skip.exec=true) \
        > target/verify/build.log 2>&1 9>&- || fail "The build failed, see target/verify/build.log"
    echo "Built in $(duration $((SECONDS - started)))"
    # Each part gets a process group of its own, which stop() ends.
    set -m
    while [ ${#waiting[@]} -gt 0 ] || [ "$running" -gt 0 ]; do
        while [ ${#waiting[@]} -gt 0 ] && [ "$running" -lt "$jobs" ]; do
            read -r part number <<< "${waiting[0]}"
            waiting=("${waiting[@]:1}")
            name=$part
            [ "${number#*/}" = 1 ] || name=$part-${number%/*}of${number#*/}
            # Times are kept, so that Maven finds the copy built.
            cp -a target/verify/build "target/verify/$name"
            (run_shard "$part" "$number" "target/verify/$name" "$index") > "target/verify/$name.log" 2>&1 < /dev/null 9>&- &
            pid=$!
            pids+=("$pid")
            name_of[$pid]=$name
            started_at[$pid]=$SECONDS
            running=$((running + 1))
            echo "$name: started, see target/verify/$name.log"
            index=$((index + 1))
            # The start of a shard takes the most: not all of the first ones at the same moment.
            [ "$running" -ge "$jobs" ] || sleep "${ASF_VERIFY_STAGGER:-15}"
        done
        status=0
        done_pid=
        # The Podman service is a child too, so the shards are named.
        wait -n -p done_pid "${!name_of[@]}" || status=$?
        name=${name_of[$done_pid]}
        unset "name_of[$done_pid]"
        running=$((running - 1))
        if [ "$status" = 0 ]; then
            echo "$name: passed in $(duration $((SECONDS - started_at[$done_pid])))"
        else
            failed+=("$name")
            echo "$name: FAILED after $(duration $((SECONDS - started_at[$done_pid])))"
        fi
    done
    set +m
    pids=()
    echo "Everything took $(duration $((SECONDS - started)))"
    if [ ${#failed[@]} -gt 0 ]; then
        echo "Failed: ${failed[*]}" >&2
        return 1
    fi
}

if [ "${1:-}" = --list ]; then
    ci_jobs | sed 's/.*/"&"/' | paste -sd, - | sed 's/.*/[&]/'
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
podman_service "$@"

for argument in "$@"; do
    case $argument in
        RecoveryIT | UpgradeIT) lock --exclusive ;;
        *) lock --shared ;;
    esac
    if [ "$argument" = all ]; then
        all
    elif is_shard "$argument"; then
        shard=${argument##*-}
        build "${argument%-*}" "${shard/of//}"
    else
        build "$argument"
    fi
    unlock
done
