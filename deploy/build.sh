#!/bin/sh
# Builds the five images from the jars that ./mvnw package made (run it first, or pass --package).
# Images are named asf/<process>:$ASF_TAG, where ASF_TAG is "dev" by default. CONTAINER_TOOL is docker or podman.
set -eu

cd "$(dirname "$0")/.."
tool=${CONTAINER_TOOL:-$(command -v podman >/dev/null 2>&1 && echo podman || echo docker)}
tag=${ASF_TAG:-dev}

if [ "${1:-}" = --package ]; then
    ./mvnw -B -ntp package -DskipTests
fi

build() {
    name=$1
    module=$2
    extra=${3:-}
    jar=$(ls "$module"/target/*-runtime-*-SNAPSHOT.jar "$module"/target/*-runtime-[0-9]*.jar 2>/dev/null | grep -v '\.original$' | head -n 1 || true)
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
# socket of Docker or Podman (Podman answers the Docker API).
build execution asf-execution/asf-execution-runtime "git tar docker.io"
build agent-worker asf-agent-worker/asf-agent-worker-runtime
