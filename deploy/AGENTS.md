# deploy

How the factory is installed on a single host and upgraded there, with sandboxes on that host or on a cluster. Not a Maven module: shell scripts, Compose files and manifests. [README.md](../README.md) ("Deploy with containers", "Upgrade") says it to operators.

## Contents

- `Containerfile`: one image per process, on a JRE 25 base image pinned by digest; runs as user 10001, `LANG=C.UTF-8`, listens on all addresses of its container. The stage `execution` adds `kubectl`, pinned by checksum, to the image of that process. `EXTRA_PACKAGES` adds Git to the control plane, which pushes branches with it, and Git, `tar` and the docker command line to execution; the others get nothing
- `build.sh`: builds `asf/scanner:$ASF_TAG` (the scanners, their rules and the vulnerability data, the stage `scanner` of the `Containerfile`; execution runs scans in it, `ASF_SANDBOX_SCANNER_IMAGE`) and `asf/<process>:$ASF_TAG` from the jars that `./mvnw package` made (`--package` runs it first; `--push <registry>` also pushes `asf/scanner` and `asf/egress-proxy`, which a cluster pulls, and no other image), and `asf/egress-proxy` from the jar of `asf-execution-egress-proxy`; execution starts a proxy of that image next to each sandbox of a repository with `egress` (`ASF_SANDBOX_EGRESS_PROXY_IMAGE` in `compose.yaml`)
- The stage `portal` of the `Containerfile` builds the web portal in a Node image pinned by digest, and only the stage `control-plane` takes its files; `build.sh` copies its sources into the context
- `prepare.sh`: from the keys and users of `.asf` (`scripts/identities.sh`) writes `deploy/run/secrets/<process>` (its key, the public keys of its callers only, and for the control plane the users and GitHub App key), `deploy/run/env/*.env` (database password, Claude credentials) and `deploy/.env`, adding only the lines that it lacks; fails before writing anything if the container socket (`ASF_CONTAINER_SOCKET` of `deploy/.env` or of the environment, else that of `asf-sandboxes.socket`) is not a socket, as Compose would make a directory there and `up` would wait for ever, or if a container started through it has the kernel of the host or no memory limit
- `asf-runsc`: the OCI runtime for isolated sandboxes on rootless Podman. For `create` it reads `linux.resources` of the bundle and runs `runsc --ignore-cgroups` in a systemd scope of the user with those limits; without them it starts nothing. Tested by `AsfRunscTest` (`asf-execution-adapter-docker`)
- `systemd/asf-sandboxes.socket` and `.service`: a Podman service for sandboxes only, with `containers/sandboxes.conf` (default runtime `asf-runsc`); `containers/asf-runsc.conf` registers the runtime for the user's other Podman without making it the default. `scripts/install-runsc.sh` installs the pinned `runsc` and `asf-runsc`
- `compose.yaml`, `compose.podman.yaml`: PostgreSQL and the five processes; networks `data`, `agents`, `sandboxes` (internal) and one `egress-*` each for the control plane, the LLM gateway and execution; only the API is published, on 127.0.0.1; workers have a stop grace period above `ASF_WORKER_SHUTDOWN_LIMIT`
- `compose.tool-servers.yaml`: gives the tool gateway a network with a way out, for external tool servers; operators add it with `ASF_COMPOSE_FILES`
- `compose.socket.yaml`, `compose.kubernetes.yaml`: one of the two, after `ASF_SANDBOX_PLATFORM` of `deploy/.env`: the container socket for execution, or the kubeconfig and the registry's images. With a cluster no process has a socket
- `compose.sh`: runs `podman-compose` with `compose.yaml`, `compose.podman.yaml` and one of those two
- `kubernetes/`: what a cluster needs (`kubectl apply -k`: namespace with the Pod Security Standard `restricted`, runtime classes, fixed policies, the account of execution), `kubeconfig.sh` (its file, with a token of limited life) and `check.sh` (the operator's test of each node, the only one of the limits and of the node's IPv6 link-local address). `scripts/cluster.sh` applies the manifests to the test cluster
- `upgrade.sh`: the one upgrade procedure: stop workers (they drain), wait for no open workflow, stop the control plane and count again (three rounds at most), replace control plane, gateways and execution, start workers. Before the control plane is replaced, a failure leaves the old release running

## Rules

- `config/suites` is mounted into the control plane alone: it holds the hidden tests of agent evaluations (`SuiteFilesTest` checks it).

- A process mounts only its own secrets and settings, and joins only the networks that it needs. Only execution gets the container socket, and with a cluster none does (execution then gets the kubeconfig); only the LLM gateway gets model credentials; only the control plane gets the database password, users and GitHub App key; only the tool gateway gets the credentials of external tool servers (`.asf/tool-credentials`), and it has no way to the internet without `compose.tool-servers.yaml`. `UpgradeIT` checks it.
- Do not give a variable of a service the name of a Compose variable that the file reads (`ASF_REPOSITORIES_FILE` for the process, `ASF_HOST_REPOSITORIES_FILE` for the host): podman-compose interpolates from the service environment too.
- No pod with Podman (`x-podman: in_pod: false`): a pod shares one network namespace and the networks would keep nothing apart.
- Sandboxes are always isolated here: `ASF_SANDBOX_ISOLATION` is a literal in `compose.yaml`, and `prepare.sh` has no switch. The runtime comes from the service behind the socket, as Podman ignores the one a client of its Docker API asks for. `--ignore-cgroups` appears only in `asf-runsc`, which sets the limits itself.
- Containers are removed, not only stopped, to replace them: podman-compose neither replaces a container whose image changed nor removes one that others depend on.
- Podman 5 or later: Podman 4.9 logs a restart of a crashed container but never starts it, so `restart: unless-stopped` does nothing there.
- Only rootless Podman is supported, not Docker: its socket would equal root on the host. The processes keep the user ID of the owner of the files (`userns_mode: keep-id`).
- Change the `Containerfile` base image only by digest, and a scanner or the rules only together with their checksum.  Add no registry to the single host: images are built where they run. Only a cluster pulls, the two images that sandboxes run.

## Tests

`UpgradeIT` in `asf-e2e-tests` (profile `upgrade`, nightly in `.github/workflows/upgrade.yml`): `./mvnw clean verify -Pupgrade -pl asf-e2e-tests -am -Dit.test=UpgradeIT -Dfailsafe.failIfNoSpecifiedTests=false`. Needs `runsc`, `asf-runsc` registered for Podman and the socket of `asf-sandboxes.socket` (or `ASF_CONTAINER_SOCKET` naming such a service). Needs rootless Podman, its service started without an idle timeout as the root `AGENTS.md` shows (not `podman.socket`, whose idle timeout breaks Testcontainers between long tests), and `podman-compose`; builds images.
