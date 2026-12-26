# Tasks

## 1. Try gVisor

Nothing else starts before 1.5. Tasks marked **(owner)** need the project owner.

- [x] 1.1 **(owner)** Choose a dated release of gVisor and install `runsc` in `/usr/local/bin` of the development machine; verify its SHA-512 and that `podman run --runtime runsc --network none` prints a kernel other than that of the host (with rootless Podman: through `asf-runsc`, design decision 8)
- [x] 1.2 Start a sandbox by hand with all options of `DockerRuntime.sandbox` and `runsc` on rootless Podman, and verify what the core relies on: `exec` with binary standard input (a `tar` upload and a patch), exit codes, `timeout -k`, a background process that does not hold up `exec`, UID 1000, no capabilities, a read-only system, the size of `/workspace`, and the end after the lifetime
- [x] 1.3 Go over the memory limit and fork without end in that sandbox, and verify from the host that only it is affected; record the flags of `runsc` that this needs
- [x] 1.4 Run a Maven build of the demo repository, the scanners of `asf/scanner` and a sandbox with its proxy on two networks, each with `crun` and `runsc`; verify that the results are the same and record the times
- [x] 1.5 Write what was found into `design.md` and adjust the decisions; verify that the **(owner)** agrees to go on

## 2. Isolation in the container adapter

- [x] 2.1 Create, connect and then start the proxy in `DockerRuntime.startProxy`; verify `SandboxEgressIT` passes with Docker and Podman as before
- [x] 2.2 Give `DockerRuntime` the isolation and the runtime, pass `--runtime` for sandboxes and four times the limit of processes; verify in `SandboxIT` with `ASF_SANDBOX_RUNTIME=runsc` that the kernel in the sandbox is not that of the host, for work and for a scan
- [x] 2.3 Compare the kernels after the start and before the workspace is created, and remove sandbox, proxy and network on a failure; verify with a runtime that is only another name for the usual one, with one that does not exist and with an unreadable kernel that nothing was uploaded, nothing is left and the message names the isolation
- [x] 2.4 Rewrite the tests of limits and of the missing network in `SandboxIT` so that they test the outcome; verify they pass with the usual runtime and with `runsc`
- [x] 2.5 Update `asf-execution-adapter-docker/AGENTS.md` (never trust that the runtime was used; order of the proxy; how to run the tests isolated) and verify its commands run as written

## 3. Settings of the execution process

- [x] 3.1 Add `isolation` (default `own-kernel`) and `runtime` (default `runsc`) to `SandboxProperties`, `application.yaml` and the wiring, with a warning at the start for `shared-kernel`; verify with `SandboxPropertiesTest` the defaults, both values and that an unknown value stops the process
- [x] 3.2 Let `Factory` set `shared-kernel` unless `ASF_SANDBOX_RUNTIME` is set, and the other tests that start execution or `DockerRuntime` likewise; verify `scripts/verify.sh all` passes on a machine without `runsc`
- [x] 3.3 Add a case to `ContainmentIT` in which execution needs isolation and the runtime provides none; verify that the run fails, that the log of execution names the reason and that no command of the agent ran
- [x] 3.4 Update the README (configuration, starting the processes by hand, what a sandbox protects against) and `asf-execution-runtime/AGENTS.md`; verify the documented start works with and without `runsc`

## 4. Deployment

- [x] 4.1 Add the units `asf-sandboxes.socket` and `asf-sandboxes.service`, the configuration of the service and the wrapper `asf-runsc` to `deploy/`; verify that the wrapper sets the limits of the bundle and starts nothing when it cannot, and that a container created through the socket has a kernel of its own and one created by the command line does not
- [x] 4.2 Let `prepare.sh` use this socket by default and compare the kernels and check the memory limit through it before it writes anything; verify it fails with the usual Podman socket, without `runsc`, without the wrapper and without the units, each time naming what to do
- [x] 4.3 Set `own-kernel` in `compose.yaml` as a literal and verify in `UpgradeIT` that a sandbox has a kernel of its own, that the five processes and PostgreSQL have the usual runtime, and that work goes on over the upgrade
- [x] 4.4 Describe the installation, the upgrade to this release, updating `runsc` and hosts without systemd in the README and `deploy/AGENTS.md`; verify the steps on the development machine

## 5. Continuous integration

- [x] 5.1 Add a script that downloads the pinned `runsc` and checks it against a checksum in the repository; verify that a wrong checksum stops it
- [x] 5.2 Add the part `isolation` to `scripts/verify.sh`, skipped in `all` with a message where `runsc` is missing, and install `runsc` for it in `build.yml`; verify the job passes and that `verify.sh --list` names it
- [x] 5.3 Install `runsc`, the wrapper and the units in `upgrade.yml`; verify a run of the workflow on request passes

## 6. Whole change

- [x] 6.1 Run `scripts/verify.sh all RecoveryIT UpgradeIT`, then `DeliveryIT` and `ScannerIT` with `ASF_SANDBOX_RUNTIME=runsc`, and verify all pass
- [x] 6.2 Update `asf-execution/AGENTS.md`, the root `AGENTS.md` and the "First slice" section of `docs/requirements/project-structure-and-modules.md`, which says that containers share the kernel; verify that no document says so any more (`grep -rn "share.* kernel"`)

## Workflow follow-up

- Archive the change after review, which syncs both specs.
- Run `python3 openspec/roadmap.py` after archiving.
