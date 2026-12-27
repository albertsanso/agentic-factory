# asf-execution-adapter-kubernetes

Implements the port of the containers with sandboxes as pods of a Kubernetes cluster, driven with `kubectl`. README.md ("Sandboxes on a cluster") says what the cluster needs; `deploy/kubernetes/` has its manifests.

## Contents

- `KubernetesRuntime`: implements `ContainerRuntime`. One pod for a sandbox; with a list of hosts also a proxy pod `<sandbox>-egress`, which owns two network policies and the sandbox pod, so that deleting it removes the rest
- `SandboxManifests`: what is created, as pure functions
- `ClusterSettings`: `asf.sandbox.kubernetes.*` and the settings of both platforms; sizes are written as the container tools take them
- `Kubectl`: the command line, always with the kubeconfig of the process and its namespace

## Rules

- A sandbox for a preview has a second container `door` in its pod (a user of its own, as the containers share processes), reached by `exec -i`; it talks to the application on the loopback of the pod. The status of a container is found by name, never by position: the cluster lists them by name.
- Never trust a runtime class or a network policy: each new sandbox is checked for the kernel of its node, and without a list of hosts it must have no network at all (`Network is unreachable`, not a refusal or a timeout); with a list, the init container runs `NetworkCheck` of the proxy before the repository's image starts. `/proc/net/dev` says nothing under gVisor.
- No result without the end marker. `exec` loses what is not read a few seconds after a command ended, and over SPDY it then exits with 0. The wrapper shell waits after the marker to be read, and is ended by a second `exec`; do not let it exit by itself.
- A command is never repeated: it may have run. Input that is cut off runs as complete input, so a failed upload leaves a sandbox that must not be used.
- Sandboxes that are being deleted or ended are gone (`baseCommit` is empty).
- One namespace belongs to one factory: ended pods of this factory are removed after an hour, and only those with its label.
- There is no sharing of the kernel here, also not for development.

## Dependencies

- Uses: `asf-execution-core`, `asf-execution-adapter-process`, Jackson; for its tests the test jar of the process module
- Used by: `asf-execution-runtime`; `asf-e2e-tests` (`ClusterIT`)

## Tests

`./mvnw test -pl asf-execution/asf-execution-adapter-kubernetes -am` (`SandboxManifestsTest`; `KubectlStandInTest`, with a program that answers as `kubectl`). `KubernetesSandboxIT`, `KubernetesSandboxEgressIT` and `KubernetesPreviewIT` run the contracts of the sandboxes on the cluster of `scripts/cluster.sh up`, only with `-Pcluster`: `scripts/verify.sh cluster`, or `scripts/cluster.sh up` and then `./mvnw verify -Pcluster -pl asf-execution/asf-execution-adapter-kubernetes -am`. The egress cases need internet access.
