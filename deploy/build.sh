#!/bin/sh
# Builds the seven images from the jars that ./mvnw package made (run it first, or pass --package).
# With --push <registry> it also pushes the two that sandboxes run, asf/scanner and asf/egress-proxy, to that
# registry, for sandboxes on a cluster; the others stay on this machine. Give each such build a tag of its own
# (ASF_TAG): a node keeps the image of a tag that it already has.
# Images are named asf/<process>:$ASF_TAG, where ASF_TAG is "dev" by default. Podman builds them.
# The image of the scanners downloads the tools, their rules and the vulnerability data, about 500 MB.
set -eu

cd "$(dirname "$0")/.."
tool=podman
tag=${ASF_TAG:-dev}

package=
registry=
while [ $# -gt 0 ]; do
    case $1 in
        --package) package=yes ;;
        --push)
            [ $# -ge 2 ] && [ -n "$2" ] || { echo "$0: --push needs a registry" >&2; exit 2; }
            registry=${2%/}
            shift
            ;;
        *) echo "usage: $0 [--package] [--push <registry>]" >&2; exit 2 ;;
    esac
    shift
done
if [ -n "$package" ]; then
    ./mvnw -B -ntp package -DskipTests
fi

# The sources of the portal, without what an earlier build on this machine left there.
copy_portal() {
    mkdir -p "$1"
    tar -C portal --exclude ./node_modules --exclude ./dist -cf - . | tar -C "$1" -xf -
}

build() {
    name=$1
    module=$2
    extra=${3:-}
    pattern=${4:--runtime-}
    jar=$(ls "$module"/target/*"$pattern"*-SNAPSHOT.jar "$module"/target/*"$pattern"[0-9]*.jar 2>/dev/null | grep -v '\.original$' | head -n 1 || true)
    if [ -z "$jar" ]; then
        echo "$0: no jar in $module/target; run ./mvnw package -DskipTests first, or pass --package" >&2
        exit 1
    fi
    context=deploy/build/$name
    rm -rf "$context"
    mkdir -p "$context"
    cp "$jar" "$context/app.jar"
    target=process
    if [ "$name" = execution ]; then
        # Its image also holds kubectl.
        target=execution
    fi
    if [ "$name" = control-plane ]; then
        # Its image also holds the web portal, which is built in a container of its own.
        target=control-plane
        copy_portal "$context/portal"
    fi
    "$tool" build --file deploy/Containerfile --target "$target" --build-arg "EXTRA_PACKAGES=$extra" \
        --tag "asf/$name:$tag" "$context"
    rm -rf "$context"
}

# Git pushes the branches of pull requests and imports what people pushed to them.
build control-plane asf-control-plane-runtime git
build llm-gateway asf-llm-gateway/asf-llm-gateway-runtime
build tool-gateway asf-tool-gateway/asf-tool-gateway-runtime
# Git clones and measures the repositories; tar moves files into sandboxes; the docker command line talks to the
# socket of Podman, which answers the Docker API.
build execution asf-execution/asf-execution-runtime "git tar docker.io"
build agent-worker asf-agent-worker/asf-agent-worker-runtime
# The proxy that each sandbox with an egress list gets; execution starts it from this image (ASF_SANDBOX_EGRESS_PROXY_IMAGE).
build egress-proxy asf-execution/asf-execution-egress-proxy "" -egress-proxy-

# The scanners that execution runs on a change (ASF_SANDBOX_SCANNER_IMAGE). Built again on a new day, it has that
# day's vulnerability data.
scanner_context=deploy/build/scanner
rm -rf "$scanner_context"
mkdir -p "$scanner_context"
cp asf-quality/asf-quality-scanner/target/asf-quality-scanner-*-SNAPSHOT.jar "$scanner_context/app.jar"
"$tool" build --file deploy/Containerfile --target scanner --build-arg "SCANNER_DATA=$(date -u +%F)" \
    --tag "asf/scanner:$tag" "$scanner_context"
rm -rf "$scanner_context"

if [ -n "$registry" ]; then
    for name in scanner egress-proxy; do
        "$tool" push "asf/$name:$tag" "$registry/asf/$name:$tag"
    done
fi
