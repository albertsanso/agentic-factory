# Tasks

## 1. Try it on a cluster

Nothing else starts before 1.6. Tasks marked **(owner)** need the project owner. What is built here is thrown away, except what 1.1 and 1.6 name.

- [x] 1.1 **(owner)** Install a pinned `kind`, and choose Docker or rootless Podman for it; verify that a cluster with two workers starts, with `runsc`, `containerd-shim-runsc-v1` and the handlers `asf-sandbox` (`network = "none"`) and `asf-sandbox-egress` on them, and that a pod of each class has a kernel other than that of its node
- [x] 1.2 Start a pod with the fields of design decision 2, and verify what the core relies on through `kubectl exec`: an upload of 200 MB by `tar` and a patch of 20 MB with equal checksums, exit codes, `timeout -k`, a background process that keeps the output open, the end marker, UID 1000, no capabilities, a read-only root, the size of `/workspace`; record the times
- [ ] 1.3 Verify the end after the lifetime, `activeDeadlineSeconds`, that orphans are reaped (`shareProcessNamespace`, else a waiting shell), and that too much memory and a fork without end harm only their pod, with `podPidsLimit` set
- [x] 1.4 Verify the checks of the network: no route in `asf-sandbox`, also to the node; in `asf-sandbox-egress` ports 3128, 3129 and that of the kubelet, with policies in effect, with policies deleted, and on a cluster whose plugin ignores them; record whether `kind` and Calico block a pod from its own node
- [x] 1.5 Break things: stop a node and record when its pods are marked for deletion; cut the connection during a command and during its output; create a pod with an unknown handler, with a missing image and with no room, and record where the reason appears
- [x] 1.6 Write what was found into `design.md` and adjust the decisions and the spec; verify that the **(owner)** agrees to go on

## 2. What both adapters share

- [x] 2.1 Create `asf-execution-adapter-process` with `Processes`, `GitSourceControl` and the parser of proxy records, taken from `asf-execution-adapter-docker`, and with its `AGENTS.md`; verify `ProcessesTest` moved along and `SandboxIT` and `SandboxEgressIT` pass unchanged
- [x] 2.2 Add `answers()` to `ContainerRuntime`, and let `ExecutionApplication` and its health use only the port; verify `ReadinessTest` and the architecture tests pass
- [x] 2.3 Move the tests that both platforms must pass to abstract classes in the test jar of the new module, with connections tested in place of interfaces; verify that both test classes of the docker adapter run as many cases as before, with Docker or Podman, with and without `ASF_SANDBOX_RUNTIME`
- [x] 2.4 Teach `Processes` to read up to an end marker on both outputs; verify with unit tests a marker split over two reads, output over the limit, output that ends without a marker, a process that keeps the output open, and output that contains a similar line

## 3. The proxy as a witness

- [x] 3.1 Let `asf-execution-egress-proxy` listen on a second port on request, and add the check of design decision 5 as a second command of its jar; verify with unit tests that it waits for the first port, and that it fails for an open second port, for an open port of the node and when the first port never answers
- [x] 3.2 Update its `AGENTS.md`; verify `SandboxEgressIT` passes with the new image and the old arguments

## 4. The cluster for tests

- [x] 4.1 Add `deploy/kubernetes/` with the namespace, runtime classes, fixed policies and account of design decision 9; verify with `kubectl auth can-i` as that account that it can do what the adapter needs and nothing in another namespace, and that a privileged pod and one with a `hostPath` are refused
- [x] 4.2 Add `scripts/cluster.sh`, which makes and removes the `kind` cluster with these manifests, `runsc` as `install-runsc.sh` pins it, and the test images; verify it works twice in a row and leaves nothing behind after it removed the cluster
- [x] 4.3 Add `kubeconfig.sh`; verify that the file works for that account only, and that the script prints when the token ends

## 5. The adapter

- [x] 5.1 Create `asf-execution-adapter-kubernetes` with the manifests of a sandbox as pure functions; verify with unit tests each field of design decision 2 and that nothing of the environment of execution is in them
- [x] 5.2 Implement `start` without a list of hosts, `baseCommit` and `remove`, with a limit on the wait and the reason of a failure; verify on the cluster that a missing image, an unknown runtime class and no room each fail with their reason and leave no pod
- [x] 5.3 Check kernel and network after the start; verify on the cluster that a class with the usual runtime, a class with a network and an unreadable kernel are refused before anything was uploaded, and that the message names class and node
- [x] 5.4 Implement `upload`, `run` and `runRaw` with the wrapper and the end marker; verify that the contract tests without a list of hosts pass on the cluster, that 20 MB of output arrive with a reader slower than the command, that no waiting wrapper is left behind, and with a stand-in for `kubectl` that a cut output, also with exit code 0, and an error of `kubectl` itself are never a result
- [x] 5.5 Implement the start with a list of hosts and `egress`: proxy pod, policies, owner, init container, cursor, and a warning for a gap in the records; verify that the contract tests with a list pass, that a sandbox is refused when the policies are gone, and that deleting the proxy removes the rest
- [x] 5.6 Remove what ended more than an hour ago, at the start and before each sandbox; verify that running sandboxes, newly ended ones and pods without the label stay
- [x] 5.7 Write `AGENTS.md` for the module with its rules (never trust a class or a policy, no result without a marker, one namespace for one factory), and update that of `asf-execution`; verify its commands run as written

## 6. Settings of the execution process

- [x] 6.1 Add `platform` and the settings of design decision 8, and wire the chosen adapter; verify with `SandboxPropertiesTest` the defaults, that a cluster without a kubeconfig, with `shared-kernel` or with a list of hosts and no proxy image stops the process, and that an unknown platform does too
- [x] 6.2 Verify with `ReadinessTest` that the process is not ready when the cluster does not answer or refuses the token, and that it starts nothing with the container tool then
- [x] 6.3 Update `asf-execution-runtime/AGENTS.md` and the settings in the README; verify that the process starts as documented against the cluster of 4.2

## 7. End to end and CI

- [x] 7.1 Let `Factory` start execution with the cluster and list its sandboxes; add `ClusterIT`, left out of a plain build like `UpgradeIT`, which delivers an intent on the cluster; verify that it passes and that no container of the local tool was made for a sandbox
- [x] 7.2 Add cases to `ClusterIT`: more sandboxes than one node holds use both nodes; a stopped node costs its run one attempt, which goes on on the other node, while a sandbox there is not disturbed
- [ ] 7.3 Add the part `cluster` to `scripts/verify.sh`, left out of `all` with a message where it cannot run, and as a job of `build.yml`; verify the job passes within its time limit and that `verify.sh --list` names it
- [x] 7.4 Update the root `AGENTS.md` and `asf-e2e-tests/AGENTS.md` with the part and its needs; verify the commands run as written

## 8. Deployment

- [x] 8.1 Add a pinned `kubectl`, checked by its checksum, to the image of execution, and `--push <registry>` to `build.sh`; verify that a wrong checksum stops the build and that exactly the two images are pushed
- [x] 8.2 Move the mount of the socket to a Compose file of its own, add `compose.kubernetes.yaml`, and let `compose.sh` and `prepare.sh` follow `ASF_SANDBOX_PLATFORM`; verify that `UpgradeIT` passes from the last release without a change to `deploy/.env`, and that with the cluster no process has a socket
- [ ] 8.3 Add `check.sh`; verify that it passes on the cluster of 4.2, and that it names the node and the fault for a node without a handler, with a network in the first class , without `podPidsLimit` and with `runsc` ignoring cgroups
- [ ] 8.4 Describe in the README what a cluster needs (nodes, plugin, manifests, registry, token and its renewal, number of workers), how to change platform and back, and what a sandbox on a cluster protects against; verify the steps on a new cluster. Update `deploy/AGENTS.md`

## 9. Whole change

- [x] 9.1 Run `scripts/verify.sh all cluster UpgradeIT` and `ScannerIT` against the cluster; verify all pass
- [x] 9.2 Update the "First slice" section and the list of modules in `docs/requirements/project-structure-and-modules.md`, which say that sandboxes are containers on one host; verify that no document says so any more without naming the cluster (`grep -rn "one host"`)

## Workflow follow-up

- Archive the change after review, which syncs the spec.
- Run `python3 openspec/roadmap.py` after archiving.
