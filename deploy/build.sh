#!/bin/sh
# Builds the six images from the jars that ./mvnw package made (run it first, or pass --package).
# Images are named asf/<process>:$ASF_TAG, where ASF_TAG is "dev" by default. Podman builds them.
set -eu

cd "$(dirname "$0")/.."
tool=podman
tag=${ASF_TAG:-dev}

if [ "${1:-}" = --package ]; then
    ./mvnw -B -ntp package -DskipTests
fi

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
    "$tool" build --file deploy/Containerfile --build-arg "EXTRA_PACKAGES=$extra" --tag "asf/$name:$tag" "$context"
    rm -rf "$context"
}

build control-plane asf-control-plane-runtime
build llm-gateway asf-llm-gateway/asf-llm-gateway-runtime
build tool-gateway asf-tool-gateway/asf-tool-gateway-runtime
# Git clones and measures the repositories; tar moves files into sandboxes; the docker command line talks to the
# socket of Podman, which answers the Docker API.
build execution asf-execution/asf-execution-runtime "git tar docker.io"
build agent-worker asf-agent-worker/asf-agent-worker-runtime
# The proxy that each sandbox with an egress list gets; execution starts it from this image (ASF_SANDBOX_EGRESS_PROXY_IMAGE).
build egress-proxy asf-execution/asf-execution-egress-proxy "" -egress-proxy-
