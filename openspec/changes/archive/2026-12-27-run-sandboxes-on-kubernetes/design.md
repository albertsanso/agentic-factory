# Design

## Context

See proposal.md for the motivation. What shapes the approach:

- The core reaches containers only through the port `ContainerRuntime`: `start`, `baseCommit`, `upload`, `run`, `runRaw`, `egress`, `remove`. Everything, Git included, enters a sandbox as a command with standard input. A caller treats a sandbox without a base commit as lost.
- `DockerRuntime` drives a command line and checks in each sandbox what it got. `Processes` and `GitSourceControl`, which it shares with any second adapter, are in its module.
- The proxy of a sandbox writes its decisions to its log, which the adapter reads.
- The deployment is Compose on one host, without a registry.

What Kubernetes documents (read on 2026-12-26):

| Fact | Consequence |
| --- | --- |
| A network policy has no effect without a plugin that enforces it, and no error says so | It must be tested in each sandbox |
| Traffic between a pod and its own node is always allowed, whatever a policy says. Plugins differ: Calico is said to drop it by default (`defaultEndpointToHostAction`) | A policy alone is weaker than `--network none`: generated code could reach the kubelet and all else that listens on the node |
| Pods that a policy selects are isolated before they start if the policy was there first; allow rules may come later | Rules exist before the pod; a check waits for what is allowed before it tests what is not |
| A limit on processes for one pod is alpha; otherwise it is `podPidsLimit` of the kubelet | The operator sets it on the nodes |
| `kubectl logs` shows only the newest log file, 10 MiB by default | Records of the proxy can be lost if nobody reads them for long |
| Pods without a network (KEP-6313, `NetworkIsolatedPods`) are alpha since 1.38 | Not yet something to build on |

`kubectl exec` has been reported to cut off output without an error ([kubernetes#124571](https://github.com/kubernetes/kubernetes/issues/124571)), said to be fixed in servers from 1.30 on. The cause was not established there.

Tried on 2026-12-26 on the development machine with rootless Podman and `runsc` 20261214.0, **not on a cluster**:

| What | Result |
| --- | --- |
| Container with a network from Podman, `runsc --network=none` | No route; each connection fails at once with "Network is unreachable", IPv4 and IPv6 |
| `/proc/net/dev` in it | **Still lists the outside interface**, so the test of `SandboxIT` for interfaces says nothing here |
| `git ls-remote git://<address>/x` as a probe | Tells "Network is unreachable" (no network) from "Connection refused" (there is one) and from a timeout (packets dropped), in about 30 ms, with nothing but the Git that each image has |
| Shell wrapper that prints an end marker after the command | Binary output intact; the exit code arrives; a background process that holds the output does not hide the marker |
| `sleep` as the first process, with an orphan that ended | It stays as a zombie, which `--init` prevents today |

Tried on 2026-12-27 on a `kind` 0.33.0 cluster (Kubernetes 1.37.0, containerd 2.3.4, two workers) with rootless Podman and `runsc` 20261214.0 on the development machine, host kernel 7.0.0:

| What | Result |
| --- | --- |
| Pod of each runtime class | Kernel `4.19.0-gvisor`, not that of its node |
| Cgroups on a rootless node | Needs `cpuset` and `io` delegated to the user, and more inotify instances than Ubuntu's 128 for three nodes. Pods then start **only** with `ignore-cgroups = "true"`: `runsc` loads a BPF device filter whenever it manages cgroups, which a user namespace may not, and `runsc create` refuses `rootless`. The sandbox then runs in the cgroup of containerd, and **no memory, processor or process limit of the pod is in effect**: after 287 MB were written in a sandbox, its pod's cgroup held 36 KB |
| Size limit of `/workspace` and `/tmp` | In effect even then: writing past it fails with "No space left on device" |
| Pod fields of decision 2 | UID 1000, all capability sets empty, `NoNewPrivs`, seccomp, read-only root, both volumes writable |
| Environment of the sandbox | `KUBERNETES_SERVICE_HOST` and its relatives are there despite `enableServiceLinks: false`; there is no token |
| Upload of 200 MB by `tar`, download of 20 MB | Equal checksums, about 1.5 to 3 s and 0.2 s |
| `exec` when the command has **ended** and its output is not yet read | **What is left is lost a few seconds later.** With a reader at 2 MB/s, 17 to 20 of 20 MB arrived. Over WebSocket `kubectl` then fails ("unexpected EOF"); over SPDY it exits with **0** |
| The same while the command still **runs** | All 20 MB arrived, also after 32 s |
| `exec` with a background process that holds the output | Waits for it (15 s); with the end marker the result is there at once |
| `timeout -k` under `runsc`, locally too | Exit 137 after the two limits, but a grandchild that ignores TERM stays alive and holds the output |
| Orphans | Reaped with `shareProcessNamespace`; without it, `sleep` as the first process keeps a zombie |
| Lifetime | The pod ends as `Succeeded`; with `activeDeadlineSeconds` as `Failed`, `DeadlineExceeded` |
| `asf-sandbox` | "Network is unreachable" to another pod, to its node, to IPv6 and to the internet, with and without policies, with `kind`'s own plugin and with Calico 3.33.1 |
| `asf-sandbox-egress` with policies | Port 3128 of the proxy connects; 3129, the kubelet of its own node and the internet time out, with both plugins. So both block a pod from its own node |
| The same with policies deleted, or accepted while nothing enforces them (`kind` without its agent) | All of them connect |
| Cut connection, WebSocket | `kubectl` exits with 1 |
| Cut connection, SPDY | `kubectl` exits with **0** and partial or no output |
| Cut while input is sent | The command sees an ordinary end of input, runs on the part that arrived and exits with 0 in the sandbox |
| Pod that cannot start | Unknown runtime class: the create is refused. Unknown handler: only in the events (`FailedCreatePodSandBox`), the pod says `ContainerCreating`. Missing image: the waiting state of the container (`ErrImageNeverPull`, `ImagePullBackOff`). No room: the condition `PodScheduled` (`Unschedulable`) |
| Node stopped, toleration 30 s, grace period 0 | `exec` ended at once; node not ready after 42 s; pod gone from the API after 73 s. The pod on the other node was not disturbed |

Not tried: too much memory and a fork without end (they need a cluster whose nodes apply limits), and a node that is cut off and not stopped.

## Goals / Non-Goals

**Goals:**

- The core and the callers of execution do not change. The port gets one method, `answers()`, which `DockerRuntime` already has.
- "No network" on the cluster is as strong as `--network none`, and does not depend on the network plugin.
- A wrong setup is noticed by what a sandbox can do, not by what was configured.

**Non-Goals:**

- Execution inside the cluster, several execution processes, moving a running sandbox.
- A queue for capacity. A sandbox that finds no room fails like any that cannot start.
- Installing or operating a cluster for the user.

## Decisions

### 1. `kubectl`, driven like the container tool

`KubernetesRuntime` in `asf-execution-adapter-kubernetes` runs `kubectl` with manifests as JSON on standard input and reads `-o json`. It is one pinned, checksummed file in the image of execution, and it brings what is hard to write: `exec` over WebSocket with an end of input, its fallback and heartbeats, and authentication. The adapter gets the same shape as `DockerRuntime` and the same `Processes`.

*Alternatives:* a Java client such as fabric8 (many dependencies, and its handling of an end of input and of cut streams would have to be tested just as much); the JDK's HTTP and WebSocket clients (no dependency, but the `exec` protocol would be ours to maintain).

`Processes`, `GitSourceControl` and the parser of proxy records move to `asf-execution-adapter-process`, which both adapters use, so that neither depends on the other.

### 2. One pod for a sandbox, hardened by its own fields and by the namespace

The pod is named like the container today (at most 50 characters) and carries the base commit as an annotation. It has the image of the repository, `runAsUser` 1000, no capabilities, no privilege escalation, the default seccomp profile, a read-only root, and `/workspace` and `/tmp` as `emptyDir` in memory with a size limit. It has no service account token, no service links, `restartPolicy: Never` and a grace period of 0, so that an evicted pod is removed without waiting for its node. The cluster still puts the address of its API into the environment; a sandbox has no token and no way there that the network check allows.

- **Resources.** Memory is requested in full, as the workspace is in memory, and so the scheduler never overfills a node. The processor is limited as today and requested with less (`cpu-request`, `500m`), as agents mostly wait for the model.
- **Lifetime.** The pod runs `sleep` for the lifetime, and `activeDeadlineSeconds`, a minute longer, ends it if that fails.
- **First process.** It must reap orphans. `shareProcessNamespace` lets the pause container do it, which gVisor supports.
- **Start.** The adapter polls until the container runs, for at most `start-timeout` (4 minutes, below the five that a worker waits). It then deletes the pod and fails with `UNAVAILABLE` and the last reason: from the answer to the create, the pod's conditions, the state of its containers or its events, as each kind of failure shows in only one of them.

The namespace enforces the Pod Security Standard `restricted`. So the credentials of execution cannot start a privileged pod or mount a directory of a node, which whoever holds the container socket today can.

### 3. A runtime class without a network, not only a policy

There are two runtime classes, both with gVisor and both limited by a node selector to nodes with the label `asf.dev/sandbox=true`:

| Runtime class | Configuration of `runsc` on the node | For |
| --- | --- | --- |
| `asf-sandbox` | `network = "none"` | Sandboxes without a list of hosts, which is the default, and scans |
| `asf-sandbox-egress` | the default | Sandboxes with a list of hosts |

The first has no route out inside its own kernel, whatever the network plugin does and also towards its node. A policy that denies everything in the namespace is there as well, as a second layer.

This needs an operator who can add a handler to containerd on the nodes. **It excludes managed clusters that do not allow that.** The owner accepted this on 2026-12-26: the factory runs only on clusters whose nodes the owner configures.

*Alternatives:*

- *Policies only.* Works everywhere, but the documented rule about the own node would weaken the default sandbox, unless each plugin is checked and configured. A sandbox with a list of hosts has to live with that (decision 5); the many without one do not.
- *Pods without a network by Kubernetes itself.* The better answer once it is stable. The setting names a runtime class and the check tests the outcome, so only the manifest would change.
- *Kata Containers.* A stronger boundary that needs KVM on the nodes. Any class that passes the checks is accepted, but only gVisor is tested and documented.

### 4. Both checks run in each sandbox, before the upload

After the container runs, and before the workspace is made:

1. **Kernel.** `/proc/sys/kernel/osrelease` in the sandbox against `status.nodeInfo.kernelVersion` of the node that runs it. Equal, empty or unreadable is a refusal, as with the container tool.
2. **Network**, without a list of hosts. A connection with Git to the address of the node, and one to an IPv6 address, must both fail with "Network is unreachable". A refusal or a timeout is not enough: both mean that there is a network. `/proc/net/dev` is not asked, as it is wrong here.
3. **Network**, with a list. See decision 5.

A failure removes the sandbox and is `UNAVAILABLE`, with a message that names the runtime class and the node.

`asf.sandbox.isolation: shared-kernel` together with the cluster stops the execution process at the start. There is no weaker mode on a cluster, also not for development.

### 5. With a list of hosts: a proxy pod, and a check of the rules from inside

The containers of a pod share their network, so the proxy is a pod of its own (`<sandbox>-egress`) with the usual runtime. The namespace has fixed policies: nothing goes in or out by default; proxies reach public addresses and the DNS of the cluster. For each sandbox there are two more:

- the sandbox may connect to port 3128 of its proxy, and to nothing else;
- the proxy accepts its sandbox, and nothing else, on ports 3128 **and 3129**.

On 3129 the proxy listens only to be a witness. The sandbox pod has an init container of the proxy's image, which runs in the same network and the same kernel before the image of the repository starts:

1. It connects to 3128 until that works, for at most 30 seconds. So the network works and the allow rule has arrived.
2. It connects to 3129, which must fail. The proxy listens there and lets the sandbox in, so only the rule about what leaves the sandbox can be what blocks it, on the node of the sandbox. A listener that is just down cannot pass for a working rule, as it is the same process as in step 1.
3. It connects to the kubelet's port on its own node, which must fail.

The three are tried again, together, until all are as they should be or 30 seconds are over: with `kind`'s plugin the traffic of a pod passed for a moment after it started, before the rules took effect, which a single try took for rules that are missing (found by `check.sh` on 2026-12-27). The repository's image still starts only after the block was seen.

If they are not as they should be by then, the init container fails, and so the container of the repository never starts. Step 3 refuses sandboxes with a list of hosts on clusters where the plugin lets pods reach their node. The README names what was tested and how to close it.

The proxy is created first and owns the policies and the sandbox pod, so that deleting it lets the cluster delete the rest. The sandbox uses the IP address of the proxy and has no DNS, as today.

*Alternatives:* a permanent witness in the cluster (one more thing to operate, and its failure looks like a block); a check when the process starts (a policy can fail on one node only, and nodes come and go).

### 6. A result needs its end marker, and the command's shell waits for it to be read

Commands run through a small shell wrapper that starts `timeout` with the command, then prints a line with a random value, the exit code and its own process ID on standard output, and one with the random value on standard error. It then turns into `sleep` for 10 minutes. `Processes` reads until it has seen both markers, removes them and closes the connection, and the adapter ends the `sleep` with a second `exec` of `kill`.

The wrapper must not end by itself: `exec` drops what the client has not read a few seconds after the command ended. Without the `sleep`, a large patch over a slow line would fail each time.

- **Incomplete output** has no marker. If the pod is gone that is `LOST`, otherwise `UNAVAILABLE`, and never a result. The bytes before a marker are complete, as both went through one stream in order. The exit code of `kubectl` says nothing here: over SPDY a cut stream ends with 0.
- **Input that is cut off** ends like complete input, and the command runs on what arrived. No marker reaches the adapter, so it is a failure, but the workspace may hold the part. A caller must not go on in such a sandbox after a failed upload.
- **Exit codes** come from the marker, so an error of `kubectl`, which also exits with 1, is not taken for one of the command.
- **Background processes** may keep the output open; nobody waits for them. Under gVisor this includes what `timeout -k` left alive.
- **A lost `kill`** leaves a `sleep` for at most 10 minutes. It holds nothing but a process.

Code in the sandbox can forge a marker. It then falsifies the result of its own command, which it can do anyway. The limit on output applies as before, and what is left out is counted before the marker.

A command is never repeated by the adapter: it may have run. If the connection breaks, `timeout` in the sandbox still ends it.

### 7. Gone means ended or being deleted

`baseCommit` answers only for a pod that is running and not marked for deletion. When a node is lost, Kubernetes notices after its grace period and evicts the pods after the toleration of the pod, which is set to 30 seconds instead of five minutes; with a grace period of 0 they are then gone from the API, in the trial 73 s after the node stopped. Until then commands fail with `UNAVAILABLE`, and after it with `LOST`, which the callers know. A node that is only out of touch for a moment loses nothing.

`remove` deletes pods and policies by label without a grace period, and waits until they are gone from the API. On a node that is cut off the container may run on for its lifetime; it has no network and no credentials, and a new attempt has another name.

Ended pods stay, unlike containers with `--rm`. At the start of the process and before each sandbox, the adapter deletes those that ended more than an hour ago, which leaves time to read the last records of a proxy. It touches only what carries its label. One namespace belongs to one factory.

### 8. Settings

| Setting | Default | |
| --- | --- | --- |
| `asf.sandbox.platform` (`ASF_SANDBOX_PLATFORM`) | `container-tool` | or `kubernetes` |
| `asf.sandbox.kubernetes.kubeconfig` (`ASF_SANDBOX_KUBECONFIG`) | none, required | A file for this account only; the usual `~/.kube/config` is never used, so that nobody runs sandboxes on a cluster by accident |
| `...namespace` | `asf-sandboxes` | |
| `...runtime-class`, `...runtime-class-egress` | `asf-sandbox`, `asf-sandbox-egress` | |
| `...cpu-request`, `...start-timeout` | `500m`, `4m` | |

Memory, processors, workspace size, lifetime and images stay the settings of both platforms. `processes` has no effect on a cluster, and the process says so at the start. Readiness asks the cluster for the namespace's pods with the credentials of the process, so an expired token shows there.

### 9. What the operator installs

`deploy/kubernetes/` holds plain manifests, applied with `kubectl apply -k`: the namespace, the runtime classes, the fixed policies, and an account with its rights. In the namespace it may manage pods and network policies, use `exec`, and read logs and events. In the cluster it may only `get` nodes, for the comparison of kernels. Two scripts go with them:

- `kubeconfig.sh` writes the file for execution with a token of limited life, and says when it ends.
- `check.sh`, run by the operator with their own rights, tests each labelled node: both runtime classes, both checks of decision 4 and 5, that too much memory ends the sandbox, and that a fork without end stops at `podPidsLimit`. A node on which `runsc` ignores cgroups passes the checks of each sandbox and applies no limit, so only this finds it. Execution cannot see these limits, and giving it the right to read the configuration of a kubelet would be far too much.

Nodes need the pinned `runsc`, its containerd shim and the two handlers, which the README describes. They must have no swap: in the first run in CI, on a runner with 3 GB of zram swap and a kubelet that tolerated it, a sandbox held 600 MB under a limit of 256 MiB. With swap off the limit held.

### 10. Images come from a registry of the operator

`build.sh --push <registry>` also pushes `asf/scanner` and `asf/egress-proxy`; the other images stay local. The existing settings name them with the registry. Credentials for pulling belong to the service account of the sandboxes in the namespace, and execution never has them. Each build needs a tag of its own, as a node keeps the image of a tag that it already has.

In Compose, the mount of the container socket moves to a file of its own. `compose.sh` adds that file or `compose.kubernetes.yaml`, which mounts the kubeconfig, depending on `ASF_SANDBOX_PLATFORM` in `deploy/.env`. With a cluster there is no container socket in any process of the factory.

### 11. One set of tests, two platforms

The tests of `SandboxIT` and `SandboxEgressIT` move to abstract classes in the test jar of `asf-execution-adapter-process`; each adapter extends them and says how it makes a runtime. What only one platform has, such as a missing runtime of Podman, stays with its adapter. The test for interfaces becomes one for connections, for both.

`scripts/cluster.sh` makes a `kind` cluster with two worker nodes, `runsc`, the two handlers, a low `podPidsLimit` and the manifests of the deployment. A part `cluster` of `scripts/verify.sh` runs `check.sh` where the nodes apply limits, then the contract there and `ClusterIT`, which delivers an intent and stops a node during a run. Like `isolation`, `all` leaves it out with a message where it cannot run.

`kind` enforces policies, so "accepted without effect" is tested by removing the policies of the namespace and of the sandbox after they were accepted, which looks the same from inside. The real case was tried once (see Context).

With Docker the nodes are not rootless. With rootless Podman `cluster.sh` must set `ignore-cgroups`, and then the cluster has no limits of pods: tests that need them are left out there with a message, and run in CI. The owner chose on 2026-12-27 to stay on Podman on the development machine.

## Risks / Trade-offs

- [The limits of a sandbox on a cluster cannot be verified on the development machine] (see Context) → CI verifies them, on nodes without swap.
- [A node with swap lets a sandbox use more memory than its limit] → The README requires nodes without swap, the default of the kubelet. `check.sh` finds a node where swap takes enough to show.
- [Clusters with fixed nodes are excluded] → Accepted by the owner (decision 3); the checks refuse them with a clear message.
- [`kind` with rootless Podman applies no limits of pods] → Accepted for the development machine; CI has Docker. `check.sh` catches the same setting on a real node.
- [A node without `podPidsLimit` lets a fork bomb take processes from its neighbours] → `check.sh` finds it, but only on nodes that existed then. The memory limit bounds the damage. A limit in the pod replaces this once it is stable.
- [All input and output passes the API server: checkouts, patches, build logs] → Fine for the tens of sandboxes that this is for. Task 1.2 measures an upload.
- [Work waits for no one: with too few nodes, starts fail and use up attempts] → The README says to set the number of workers and `ASF_WORKER_CONCURRENCY` to what the nodes hold.
- [A quiet proxy log is rotated after 10 MiB, some 70,000 requests] → Records have numbers, so a gap is logged as a warning.
- [The token ends] → Readiness fails, and the README says how to renew it.
- [The comparison of kernels trusts what the node reports] → A node that lies is already lost.

## Migration Plan

1. Nothing changes for those who do nothing: the platform stays the container tool. An upgrade needs the new `compose.sh`, which adds the mount of the socket itself.
2. To change to a cluster: prepare the nodes, apply the manifests, run `check.sh`, push the images, write the kubeconfig and set `ASF_SANDBOX_PLATFORM`. Stop the workers first and let their runs end: sandboxes of the other platform are not found, and their runs would count as lost.
3. To go back, remove the setting, again without running work. No data changes.
