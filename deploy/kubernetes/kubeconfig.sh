#!/bin/sh
# Writes the kubeconfig of the execution process: the account asf-execution of this cluster, with a token of limited
# life. Run it with your own rights (the current context of kubectl), and again before the token ends.
#
#   deploy/kubernetes/kubeconfig.sh <file> [duration]     duration as for "kubectl create token", by default 720h
set -eu

fail() {
    echo "$0: $1" >&2
    exit 1
}

[ $# -ge 1 ] || fail "usage: $0 <file> [duration]"
file=$1
duration=${2:-720h}
namespace=asf-sandboxes

view() {
    kubectl config view --raw --minify --flatten -o "jsonpath=$1"
}
server=$(view '{.clusters[0].cluster.server}')
authority=$(view '{.clusters[0].cluster.certificate-authority-data}')
[ -n "$server" ] && [ -n "$authority" ] || fail "the current context names no server with a certificate authority"
token=$(kubectl -n "$namespace" create token asf-execution --duration="$duration")

(
    umask 077
    mkdir -p "$(dirname "$file")"
    cat > "$file.new" <<CONFIG
apiVersion: v1
kind: Config
clusters:
  - name: asf
    cluster:
      server: $server
      certificate-authority-data: $authority
users:
  - name: asf-execution
    user:
      token: $token
contexts:
  - name: asf
    context: {cluster: asf, user: asf-execution, namespace: $namespace}
current-context: asf
CONFIG
)
mv "$file.new" "$file"

# The cluster may give a shorter life than asked for, so the token says when it ends.
payload=$(printf '%s' "$token" | cut -d. -f2 | tr '_-' '/+')
while [ $((${#payload} % 4)) -ne 0 ]; do payload="$payload="; done
expires=$(printf '%s' "$payload" | base64 -d | sed -n 's/.*"exp":\([0-9]*\).*/\1/p')
echo "Wrote $file. The token ends on $(date -d "@$expires" '+%Y-%m-%d %H:%M:%S %Z'); run this again before then."
