#!/usr/bin/env bash
# The cluster of the tests of sandboxes: kind with two worker nodes, gVisor as install-runsc.sh pins it, the two
# handlers, the manifests of deploy/kubernetes and the images of the tests. Only for tests.
#
#   scripts/cluster.sh up      makes it anew, and writes the kubeconfigs into $(scripts/cluster.sh dir)
#   scripts/cluster.sh down    removes it, and everything this script made
#   scripts/cluster.sh dir     prints that directory
#   scripts/cluster.sh check   says what is missing to make the cluster here, if anything
#   scripts/cluster.sh load <image>   copies an image of the container tool to the nodes
#   scripts/cluster.sh nodes   runs deploy/kubernetes/check.sh on it, where its nodes apply limits
#
# It needs kind (the version below), kubectl, and Docker or rootless Podman (ASF_CONTAINER_CLI). With rootless Podman
# the nodes cannot set the limits of pods, so sandboxes there have none ("limits" in that directory says so), and the
# user needs the controllers cpu, cpuset, io, memory and pids delegated, and more inotify instances; see below.
# Otherwise the machine must have no swap, which would let a sandbox use more memory than its limit.
set -euo pipefail

name=asf-test
kind_version=v0.33.0
node_image=kindest/node:v1.37.0@sha256:a1ed56cfb0e7b93589bdf97c8cd566405a265939e3620fc4f5de89adff580ae5
sandbox_image=docker.io/library/maven:3-eclipse-temurin-25
proxy_image=localhost/asf-test/egress-proxy:cluster
# Low, so that a fork without end is seen to stop.
pod_pids_limit=512

root=$(cd "$(dirname "$0")/.." && pwd)
dir=${XDG_CACHE_HOME:-$HOME/.cache}/asf-cluster

fail() {
    echo "$0: $1" >&2
    exit 1
}

engine() {
    if [ -n "${ASF_CONTAINER_CLI:-}" ]; then
        echo "$ASF_CONTAINER_CLI"
    elif command -v docker > /dev/null; then
        echo docker
    else
        echo podman
    fi
}

rootless() {
    [ "$(engine)" = podman ] && [ "$(id -u)" != 0 ]
}

kind_() {
    if [ "$(engine)" = podman ]; then
        KIND_EXPERIMENTAL_PROVIDER=podman
        export KIND_EXPERIMENTAL_PROVIDER
    fi
    if rootless; then
        systemd-run --user --scope --quiet -p Delegate=yes -- kind "$@"
    else
        kind "$@"
    fi
}

require() {
    for tool in kind kubectl "$(engine)"; do
        command -v "$tool" > /dev/null || fail "$tool is not installed"
    done
    kind version | grep -q " $kind_version " || fail "kind $kind_version is needed: $(kind version)"
    if rootless; then
        local group=/sys/fs/cgroup/user.slice/user-$(id -u).slice/user@$(id -u).service/cgroup.subtree_control
        for controller in cpu cpuset io memory pids; do
            grep -qw "$controller" "$group" || fail "the controller $controller is not delegated to you. As root:
  mkdir -p /etc/systemd/system/user@.service.d
  printf '[Service]\nDelegate=cpu cpuset io memory pids\n' > /etc/systemd/system/user@.service.d/delegate.conf
  systemctl daemon-reload
then: systemctl --user daemon-reexec"
        done
        [ "$(sysctl -n fs.inotify.max_user_instances)" -ge 512 ] || fail "too few inotify instances for three nodes. As root:
  sysctl -w fs.inotify.max_user_instances=512 fs.inotify.max_user_watches=524288"
    else
        # Below the line of headings, /proc/swaps has one line for each swap in use.
        [ "$(wc -l < /proc/swaps)" -le 1 ] || fail "swap is on, so the limits of memory would not hold. As root:
  swapoff -a"
    fi
}

# The configuration of kind, with runsc from $dir mounted into the workers.
configuration() {
    local ignore=
    rootless && ignore='ignore-cgroups = "true"'
    printf '[runsc_config]\n  network = "none"\n  %s\n' "$ignore" > "$dir/asf-sandbox.toml"
    printf '[runsc_config]\n  %s\n' "$ignore" > "$dir/asf-sandbox-egress.toml"
    cat <<CONFIG
kind: Cluster
apiVersion: kind.x-k8s.io/v1alpha4
name: $name
kubeadmConfigPatches:
- |
  kind: KubeletConfiguration
  podPidsLimit: $pod_pids_limit
containerdConfigPatches:
- |
CONFIG
    local class
    for class in asf-sandbox asf-sandbox-egress; do
        cat <<CONFIG
  [plugins.'io.containerd.cri.v1.runtime'.containerd.runtimes.$class]
    runtime_type = "io.containerd.runsc.v1"
    [plugins.'io.containerd.cri.v1.runtime'.containerd.runtimes.$class.options]
      TypeUrl = "io.containerd.runsc.v1.options"
      ConfigPath = "/etc/containerd/$class.toml"
CONFIG
    done
    echo "nodes:"
    echo "- role: control-plane"
    local file
    for _ in 1 2; do
        echo "- role: worker"
        echo "  labels: {asf.dev/sandbox: \"true\"}"
        echo "  extraMounts:"
        for file in runsc containerd-shim-runsc-v1 gvisor-bin; do
            echo "  - {hostPath: $dir/runsc/$file, containerPath: /usr/local/bin/$file, readOnly: true}"
        done
        for file in asf-sandbox.toml asf-sandbox-egress.toml; do
            echo "  - {hostPath: $dir/$file, containerPath: /etc/containerd/$file, readOnly: true}"
        done
    done
}

load() {
    local image=$1 archive
    "$(engine)" image inspect "$image" > /dev/null 2>&1 || "$(engine)" pull "$image"
    archive=$(mktemp "$dir/image.XXXXXX")
    "$(engine)" save "$image" > "$archive"
    kind_ load image-archive "$archive" --name "$name"
    rm "$archive"
}

proxy_jar() {
    find "$root/asf-execution/asf-execution-egress-proxy/target" -maxdepth 1 -name 'asf-execution-egress-proxy-*.jar' \
        ! -name '*-tests.jar' 2> /dev/null | head -1
}

down() {
    kind_ delete cluster --name "$name" 2>&1 || true
    # With rootless Podman kind can report an error about the network of a node that it removed all the same.
    local left
    left=$("$(engine)" ps --all --quiet --filter "label=io.x-k8s.kind.cluster=$name")
    [ -z "$left" ] || fail "containers of the cluster are left: $left"
    rm -rf "$dir"
}

up() {
    require
    down
    mkdir -p "$dir/runsc"
    "$root/scripts/install-runsc.sh" "$dir/runsc"
    configuration > "$dir/cluster.yaml"
    kind_ create cluster --config "$dir/cluster.yaml" --image "$node_image" --kubeconfig "$dir/admin.kubeconfig" \
        --wait 3m
    export KUBECONFIG=$dir/admin.kubeconfig
    # Or a sandbox behind a proxy reaches its node by IPv6 link-local. For the links of pods that start from now on.
    local node
    for node in $("$(engine)" ps --filter "label=io.x-k8s.kind.cluster=$name" --format '{{.Names}}' | grep worker); do
        "$(engine)" exec "$node" sysctl -q -w net.ipv6.conf.default.disable_ipv6=1
    done
    kubectl wait --for=condition=Ready nodes --all --timeout=3m
    kubectl apply -k "$root/deploy/kubernetes"

    # Built each time, so that the nodes never get the jar of an earlier state of the sources.
    "$root/mvnw" -q -f "$root/pom.xml" package -DskipTests -pl asf-execution/asf-execution-egress-proxy -am
    mkdir -p "$dir/proxy"
    cp "$(proxy_jar)" "$dir/proxy/app.jar"
    "$(engine)" image inspect "$sandbox_image" > /dev/null 2>&1 || "$(engine)" pull "$sandbox_image"
    printf 'FROM %s\nCOPY app.jar /app/app.jar\n' "$sandbox_image" > "$dir/proxy/Containerfile"
    "$(engine)" build --file "$dir/proxy/Containerfile" --tag "$proxy_image" "$dir/proxy"
    load "$sandbox_image"
    load "$proxy_image"

    "$root/deploy/kubernetes/kubeconfig.sh" "$dir/execution.kubeconfig" 24h
    rootless && echo none > "$dir/limits" || echo full > "$dir/limits"
    echo "The cluster $name is up; its files are in $dir."
}

case ${1:-} in
    up) up ;;
    down) require; down ;;
    nodes)
        require
        [ -d "$dir" ] || fail "there is no test cluster; run $0 up"
        if [ "$(cat "$dir/limits")" = full ]; then
            KUBECONFIG=$dir/admin.kubeconfig "$root/deploy/kubernetes/check.sh" "$proxy_image" "$sandbox_image"
        else
            echo "The nodes apply no limits of pods, so deploy/kubernetes/check.sh is not run."
        fi
        ;;
    dir) echo "$dir" ;;
    check) require ;;
    load)
        [ $# -eq 2 ] || fail "usage: $0 load <image>"
        require
        [ -d "$dir" ] || fail "there is no test cluster; run $0 up"
        load "$2"
        ;;
    *) fail "usage: $0 up|down|dir|check|nodes|load <image>" ;;
esac
