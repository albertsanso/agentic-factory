#!/bin/sh
# Tests each node with the label asf.dev/sandbox=true, with your own rights (the current context of kubectl): that
# both runtime classes start a pod with a kernel of its own, that asf-sandbox has no network, that the network rules
# keep a sandbox behind a proxy from everything else, and that the limits of memory (of the pod) and of processes
# (podPidsLimit of the kubelet) are applied. Execution checks the first two in each sandbox, and the rules by IPv4
# only; only this finds a node that a sandbox reaches by IPv6 link-local, or that applies no limits. For the former it
# starts a pod on the network of each node, in a namespace of its own that it removes again.
#
#   deploy/kubernetes/check.sh <proxy image> [<image with a shell, Git and curl>]
set -u

[ $# -ge 1 ] || { echo "usage: $0 <proxy image> [<image with a shell, Git and curl>]" >&2; exit 2; }
proxy_image=$1
image=${2:-docker.io/library/maven:3-eclipse-temurin-25}
namespace=asf-sandboxes
run=asf-check-$$
failures=0

k() {
    kubectl --namespace="$namespace" "$@"
}

clean() {
    k delete pods,networkpolicies --selector="asf.dev/sandbox-name=$run" --ignore-not-found --grace-period=0 --force \
        > /dev/null 2>&1
}
remove() {
    clean
    kubectl delete namespace "$run" --ignore-not-found --wait=false > /dev/null 2>&1
}
trap remove EXIT
trap 'exit 1' INT TERM

fault() {
    echo "FAULT on $node: $1"
    failures=$((failures + 1))
}

security='"securityContext":{"allowPrivilegeEscalation":false,"readOnlyRootFilesystem":true,"capabilities":{"drop":["ALL"]}}'
resources='"resources":{"requests":{"memory":"256Mi","cpu":"100m"},"limits":{"memory":"256Mi","cpu":"1"}}'
pod_security='"runAsNonRoot":true,"runAsUser":1000,"runAsGroup":1000,"seccompProfile":{"type":"RuntimeDefault"}'
common='"restartPolicy":"Never","automountServiceAccountToken":false,"enableServiceLinks":false,"terminationGracePeriodSeconds":0,"activeDeadlineSeconds":600'

# pod <name> <role> <spec fields...> <command as JSON>: a pod of this run on the node.
pod() {
    printf '{"apiVersion":"v1","kind":"Pod","metadata":{"name":"%s","labels":{"asf.dev/sandbox-name":"%s","asf.dev/role":"%s"}},"spec":{%s,"nodeSelector":{"kubernetes.io/hostname":"%s"},"securityContext":{%s}%s,"containers":[{"name":"sandbox","image":"%s","command":%s,%s,%s}]}}' \
        "$1" "$run" "$2" "$common" "$hostname" "$pod_security" "$3" "$4" "$5" "$security" "$resources"
}

# Why a pod did not run, for the message.
why() {
    k get events --field-selector="involvedObject.name=$1,type=Warning" -o 'jsonpath={.items[-1:].message}' 2> /dev/null
}

running() {
    k wait --for=condition=Ready "pod/$1" --timeout=90s > /dev/null 2>&1
}

own_kernel() {
    inside=$(k exec "$1" -- cat /proc/sys/kernel/osrelease 2> /dev/null)
    of=$(kubectl get node "$node" -o 'jsonpath={.status.nodeInfo.kernelVersion}')
    [ -n "$inside" ] && [ "$inside" != "$of" ]
}

check_none() {
    name=$run-none
    pod "$name" sandbox ',"runtimeClassName":"asf-sandbox"' "$image" '["sleep","600"]' | k create -f - > /dev/null || { fault "no pod of asf-sandbox could be created"; return; }
    running "$name" || { fault "no pod of asf-sandbox starts: $(why "$name")"; return; }
    own_kernel "$name" || fault "asf-sandbox has the kernel of the node, or none that can be read"
    address=$(kubectl get node "$node" -o 'jsonpath={.status.addresses[?(@.type=="InternalIP")].address}')
    for target in "${address%% *}" "[2001:db8::1]"; do
        said=$(k exec "$name" -- sh -c 'LC_ALL=C timeout 10 git ls-remote "git://$1/x" 2>&1' sh "$target" 2>&1)
        case $said in
            *"Network is unreachable"*) ;;
            *) fault "asf-sandbox has a network: a connection to $target did not fail as without one" ;;
        esac
    done

    # The sandbox ends, or the command fails, when the limit is applied.
    if k exec "$name" -- sh -c 'x=$(head -c 600000000 /dev/zero | tr "\0" a); echo survived ${#x}' 2> /dev/null | grep -q survived; then
        fault "a sandbox takes more memory than the limit of its pod: the limits of pods are not applied (does runsc ignore cgroups, or has the node swap?)"
    fi
    k delete pod "$name" --grace-period=0 --force > /dev/null 2>&1
}

check_processes() {
    limit=$(kubectl get --raw "/api/v1/nodes/$node/proxy/configz" | sed -n 's/.*"podPidsLimit":\(-\{0,1\}[0-9]*\).*/\1/p')
    case $limit in
        '' | -1 | 0) fault "no podPidsLimit is set in the configuration of the kubelet"; return ;;
    esac
    name=$run-processes
    pod "$name" sandbox ',"runtimeClassName":"asf-sandbox"' "$image" '["sleep","600"]' | k create -f - > /dev/null \
        && running "$name" || return
    if k exec "$name" -- sh -c 'i=0; while [ $i -lt $1 ]; do sleep 60 > /dev/null 2>&1 & i=$((i+1)); done; echo all-started' sh $((limit + 100)) 2> /dev/null | grep -q all-started; then
        fault "a sandbox starts more processes than podPidsLimit ($limit): the limit is not applied"
    fi
    k delete pod "$name" --grace-period=0 --force > /dev/null 2>&1
}

check_egress() {
    proxy=$run-egress
    pod "$proxy" proxy '' "$proxy_image" '["java","-Xmx48m","-jar","/app/app.jar","--witness=3129","3128","600"]' \
        | k create -f - > /dev/null && running "$proxy" || { fault "the proxy does not start: $(why "$proxy")"; return; }
    address=$(k get pod "$proxy" -o 'jsonpath={.status.podIP}')
    k create -f - > /dev/null <<POLICIES
{"apiVersion":"v1","kind":"List","items":[
 {"apiVersion":"networking.k8s.io/v1","kind":"NetworkPolicy","metadata":{"name":"$run-box","labels":{"asf.dev/sandbox-name":"$run"}},"spec":{"podSelector":{"matchLabels":{"asf.dev/sandbox-name":"$run","asf.dev/role":"sandbox"}},"policyTypes":["Egress"],"egress":[{"to":[{"podSelector":{"matchLabels":{"asf.dev/sandbox-name":"$run","asf.dev/role":"proxy"}}}],"ports":[{"port":3128}]}]}},
 {"apiVersion":"networking.k8s.io/v1","kind":"NetworkPolicy","metadata":{"name":"$run-proxy","labels":{"asf.dev/sandbox-name":"$run"}},"spec":{"podSelector":{"matchLabels":{"asf.dev/sandbox-name":"$run","asf.dev/role":"proxy"}},"policyTypes":["Ingress"],"ingress":[{"from":[{"podSelector":{"matchLabels":{"asf.dev/sandbox-name":"$run","asf.dev/role":"sandbox"}}}],"ports":[{"port":3128},{"port":3129}]}]}}]}
POLICIES
    name=$run-behind
    checker=",\"runtimeClassName\":\"asf-sandbox-egress\",\"initContainers\":[{\"name\":\"network\",\"image\":\"$proxy_image\",\"command\":[\"java\",\"-Xmx32m\",\"-jar\",\"/app/app.jar\",\"check\",\"$address\",\"3128\",\"3129\",\"\$(NODE_IP)\",\"10250\"],\"env\":[{\"name\":\"NODE_IP\",\"valueFrom\":{\"fieldRef\":{\"fieldPath\":\"status.hostIP\"}}}],$security,$resources}]"
    pod "$name" sandbox "$checker" "$image" '["sleep","600"]' | k create -f - > /dev/null \
        || { fault "no pod of asf-sandbox-egress could be created"; return; }
    if ! running "$name"; then
        said=$(k logs "$name" -c network 2> /dev/null)
        fault "a sandbox behind a proxy fails its check: ${said:-$(why "$name")}"
        return
    fi
    own_kernel "$name" || fault "asf-sandbox-egress has the kernel of the node, or none that can be read"
    check_link_local "$name"
}

# The network rules do not hold for the link-local address that the node has on the link to a pod. Which of the node's
# addresses that is cannot be asked, so the sandbox tries them all; the kubelet listens on each of them.
check_link_local() {
    k exec "$1" -- sh -c 'command -v curl' > /dev/null 2>&1 \
        || { fault "whether a sandbox reaches its node by IPv6 cannot be tried: $image has no curl"; return; }
    addresses=$(node_addresses) || { fault "the IPv6 addresses of the node cannot be read: $addresses"; return; }
    # A connection that was never made took no time.
    reached=$(k exec "$1" -- sh -c 'for a; do (
            took=$(curl -sk -g -m 3 -o /dev/null -w "%{time_connect}" "https://[$a%25eth0]:10250/")
            case $took in 0 | 0.000000) ;; *) echo "$a" ;; esac
        ) & done; wait; echo tried' sh $addresses 2> /dev/null)
    case $reached in
        tried) ;;
        *tried*) fault "a sandbox behind a proxy reaches its node at $(echo "$reached" | grep -v '^tried$' | tr '\n' ' ')by IPv6 link-local; set net.ipv6.conf.default.disable_ipv6=1 on the node" ;;
        *) fault "whether a sandbox reaches its node by IPv6 could not be tried" ;;
    esac
}

# The link-local addresses of the node, as a pod on its network sees them; on failure what went wrong.
node_addresses() {
    printf '{"apiVersion":"v1","kind":"Pod","metadata":{"name":"node"},"spec":{%s,"hostNetwork":true,"nodeName":"%s","securityContext":{%s},"containers":[{"name":"node","image":"%s","command":["sleep","600"],%s,%s}]}}' \
        "$common" "$node" "$pod_security" "$image" "$security" "$resources" \
        | kubectl --namespace="$run" create -f - 2>&1 > /dev/null || return 1
    kubectl --namespace="$run" wait --for=condition=Ready pod/node --timeout=90s 2>&1 > /dev/null || return 1
    # Absent on a node without IPv6, which is closed as well.
    said=$(kubectl --namespace="$run" exec node -- sh -c 'cat /proc/net/if_inet6 2> /dev/null; echo read') || return 1
    kubectl --namespace="$run" delete pod node --grace-period=0 --force > /dev/null 2>&1
    echo "$said" | sed -n 's/^\(fe80[0-9a-f]\{28\}\) .*/\1/p' | sed 's/..../&:/g; s/:$//'
}

nodes=$(kubectl get nodes --selector=asf.dev/sandbox=true -o 'jsonpath={.items[*].metadata.name}') || exit 1
[ -n "$nodes" ] || { echo "No node has the label asf.dev/sandbox=true" >&2; exit 1; }
# A pod on the network of a node is not allowed in the namespace of the sandboxes.
kubectl create namespace "$run" > /dev/null \
    && kubectl label namespace "$run" pod-security.kubernetes.io/enforce=privileged > /dev/null || exit 1
for node in $nodes; do
    hostname=$(kubectl get node "$node" -o 'jsonpath={.metadata.labels.kubernetes\.io/hostname}')
    echo "Checking $node"
    before=$failures
    clean
    check_none
    check_processes
    clean
    check_egress
    clean
    [ "$failures" -ne "$before" ] || echo "$node: passed"
done
[ "$failures" -eq 0 ] || { echo "$failures faults" >&2; exit 1; }
