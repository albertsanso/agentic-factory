# Design

## Context

See proposal.md for the motivation. What shapes the approach:

- `DockerRuntime` drives the command line of Docker or Podman. A sandbox runs `sleep`, and everything else, Git included, enters it with `exec` and standard input. A runtime without a working `exec` is of no use.
- In the deployment, execution has the docker command line and the socket of rootless Podman. Only rootless Podman is supported there. Development uses Docker or Podman; CI uses Docker, and Podman in `upgrade.yml`.
- Images are built where they run, and there is no registry.

Tried on Podman 5.7 on 2026-12-26, in a store of its own, with a wrapper around `crun` as the second runtime:

| Way to choose the runtime | Result |
| --- | --- |
| `podman run --runtime X` | Used |
| `HostConfig.Runtime` over the Docker API, which is what `docker run --runtime X` sends | **Ignored without an error**, also for a runtime that does not exist: the container gets `crun` |
| `[engine] runtime = "X"` in the configuration of the Podman service | Used for every container created through that service |
| The same, and X does not exist | Tried with `podman run`: it fails, with no fallback |
| `exec` by a Podman whose configuration does not know X, in a container that has it | Fails, so all who use a sandbox need the runtime in their configuration |

gVisor was tried next, before anything was built on it.

Tried with `runsc` 20261214.0 on rootless Podman 5.7 (cgroup v2, systemd cgroup manager) on 2026-12-26. The release is an archive: `runsc` needs the folder `gvisor-bin/` next to it.

| What | Result |
| --- | --- |
| `podman run --runtime runsc` | **Fails**: "systemd error: Access denied", as `runsc` asks the system's systemd for the cgroup |
| `runsc` pointed at the user's bus, or `--cgroup-manager=cgroupfs` (also with `--cgroup-parent`, `--cgroups=split`, a delegated scope) | **Fails**: it cannot write `/sys/fs/cgroup/cgroup.subtree_control`. By its source, the `cgroupfs` driver always writes from the root, and the `systemd` driver builds the path of the system manager |
| `runsc --ignore-cgroups` | Starts, without any limit |
| The wrapper of decision 8, with all options of `DockerRuntime.sandbox` | Kernel `4.19.0-gvisor`; binary standard input (`tar` and a patch), exit codes, `timeout -k` (124 and 137), background processes, UID 1000, no capabilities, a read-only system, the size of `/workspace` and the end after the lifetime work as before. The scope has the limits of memory, swap, CPUs and tasks |
| Too much memory; a fork bomb | Only that sandbox ends; another one goes on answering |
| 8 busy loops with 2 CPUs | 20 CPU seconds in 10 s |
| Processes under a limit of 512 tasks | 100 sleeping processes are about 250 host threads; 300 end the whole sandbox. 2000 Java threads in one process run |
| Maven `test` of two modules of this project (224 tests) | Same result; 4.9 s with `crun`, 7.6 s with `runsc` (first run: 8.3 s and 12 s) |
| `asf-scan` on a change with a planted secret, weak code and a vulnerable library | Identical documents |
| Proxy created, connected, then started | Listed host reached, unlisted refused, no other route, both recorded |
| Proxy started, then connected | **Fails**: no request gets through |
| Podman service that registers the wrapper and makes it the default, container created over the Docker API | Isolated, limits set. A `podman` that does not know the runtime cannot `exec` into it or stop it; one that only registers it can, and keeps its own default |

`/sys/class/net` does not exist in the sandbox. Docker with `runsc` (rootful) has not been tried.

## Goals / Non-Goals

**Goals:**

- The boundary on the single host of today, with the port `ContainerRuntime` and the core of execution unchanged.
- A wrong setup is noticed by what the sandbox is, not by what was configured.

**Non-Goals:**

- Kubernetes, several nodes, a registry (`run-sandboxes-on-kubernetes`).
- Protection against a flaw in gVisor itself, or against side channels of the processor.
- Another boundary around the processes of the factory.

## Decisions

### 1. gVisor, with its default platform

`runsc` is an OCI runtime that Docker and Podman can start (rootless Podman only through the wrapper of decision 8), supports `exec`, and its default platform (systrap) does not use `/dev/kvm`. So it also works on virtual machines without nested virtualisation and on this development machine, where `/dev/kvm` is missing (the log says that the processor offers no SVM, probably switched off in the firmware).

*Alternatives:*

- *Kata Containers.* A stronger boundary, but its documentation (3.2) says that Podman is not supported, and it needs KVM. It is for the cluster.
- *krun (libkrun with crun).* Runs with rootless Podman, needs KVM, and by the reports found `podman exec` does not enter its virtual machine.
- *Firecracker directly.* Needs KVM and our own images of kernel and file system, network and an agent for `exec`: a container tool written again.

### 2. The kernel is compared in each sandbox

After the container started and before the workspace is created or anything is uploaded, `DockerRuntime.start` reads `/proc/sys/kernel/osrelease` with `exec` and compares it with the kernel that the container tool reports for its host (`info`; the fields of Docker and Podman differ). If they are equal or one is missing or empty, it removes the container, with its proxy and network, and fails with `UNAVAILABLE` and a message that names the isolation.

The table above is the reason: the way that the deployment works today would accept `--runtime runsc` and isolate nothing. The comparison is also the first scenario of the spec, holds for any later runtime, and costs one `exec` for each sandbox. The kernel of the host comes from the tool, not from the `/proc` of execution, because with Docker Desktop these are different machines and every container would pass.

`UNAVAILABLE` is what every other failure of the container tool is: attempts are used up and the run fails, or a check blocks the work item. With the worker's wait of five minutes for a sandbox, the run of a work item fails after about a quarter of an hour, as for any sandbox that cannot start. `REJECTED` would hand the message to the agent as the result of a tool call, and the agent would go on without a sandbox.

*Alternatives:* trusting `inspect` (it says what was configured, not what runs); a check at startup only (the setup can change while the process runs, and it needs an image that may not be there yet).

### 3. Two settings, isolated by default

- `asf.sandbox.isolation` (`ASF_SANDBOX_ISOLATION`): `own-kernel` (default) or `shared-kernel`, which logs a warning at the start.
- `asf.sandbox.runtime` (`ASF_SANDBOX_RUNTIME`): the runtime to ask for, `runsc` by default, which suits Docker. With rootless Podman started by hand it is `asf-runsc`. It is not used with `shared-kernel`.

With `own-kernel`, `DockerRuntime` passes `--runtime` for the sandbox. The proxy of a sandbox runs our own code and does not ask for it. `compose.yaml` sets `own-kernel` as a literal, so that no variable of `deploy/.env` changes it.

A default that isolates makes a new developer do something first. The other default would leave every installation that missed the notes of the release as it is today, without anyone noticing. The end-to-end tests set `shared-kernel` unless they are asked to isolate, so that `scripts/verify.sh` needs nothing new.

### 4. A Podman service for sandboxes in the deployment

As the Docker API cannot choose the runtime, the service behind the socket must. The deployment gets a pair of systemd user units, `asf-sandboxes.socket` and `asf-sandboxes.service`, with the socket `$XDG_RUNTIME_DIR/asf/sandboxes.sock`. The service runs `podman system service` with `CONTAINERS_CONF_OVERRIDE` naming a file that registers `asf-runsc` and sets `runtime = "asf-runsc"`. `ASF_CONTAINER_SOCKET` names this socket, and nothing else in `compose.yaml` changes. Compose goes on using the command line of the operator, so the processes of the factory keep the usual runtime.

Both services use one store, so images built by `build.sh` are there, and sandboxes that the old release started can still be read and removed. The operator's own `containers.conf` registers `asf-runsc` as well, without making it the default, so that their `podman exec` and `podman rm` work on sandboxes too.

`prepare.sh` starts a container through that socket, compares the kernels as above, checks that its memory limit is on its cgroup, and fails before it writes anything.

*Alternatives:* `runtime = "runsc"` in the operator's `containers.conf` (would put PostgreSQL and the five processes in gVisor as well, and all else that the user runs); the native command line of Podman in the execution container with the remote API (another client in the image, and the per-container runtime of that API is untested).

### 5. The proxy is connected before it starts

`startProxy` runs the proxy and then connects it to the internal network. In the deployment the proxy also gets `runsc`, whose network stack takes over the interfaces that it finds at the start, so it would probably not see the second one. The proxy is therefore created, connected and then started, for every runtime. Its first network stays the outbound one, which gives it its route.

*Alternative:* `--network` twice in one `run`: needs a newer Docker command line, and which network gives the route is then up to the tool.

### 6. Limits are tested by what happens

`SandboxIT` reads `/sys/fs/cgroup/memory.max` and `/sys/class/net` inside the sandbox, which show the kernel of gVisor there, if anything. gVisor leaves limits to the cgroup of the host. Tests of limits and of the missing network therefore do what is forbidden (use too much memory, fork without end, open a connection) and check the outcome from outside. They run against either runtime, so that isolation cannot quietly drop a limit. In `ContainmentIT` an isolated sandbox that reaches its limit of memory or processes holds nothing, as it ends, and `top` does not show the processes inside it. A limit on processes counts threads of gVisor on the host and not the processes in the sandbox, about two for each, and reaching it ends the sandbox. With `own-kernel`, `DockerRuntime` therefore passes four times `asf.sandbox.processes` to `--pids-limit`, so that the setting allows at least as many processes as before, in fact about twice as many (about 1000 for 512). The proxy keeps the usual runtime limits.

### 7. Where it is tested

- `build.yml`: a part `isolation` of `scripts/verify.sh`, with `SandboxIT`, `SandboxEgressIT` and `ContainmentIT` on Docker with `runsc`.
- `upgrade.yml`: rootless Podman through the units of the deployment, which is the only place where decisions 4 and 8 are tested.
- Locally `ASF_SANDBOX_RUNTIME=runsc` makes the tests isolate; without it they do not.

`runsc` is pinned by its dated release and a checksum kept in the repository, as the scanners are.

### 8. A wrapper applies the limits on rootless Podman

`asf-runsc` is a shell script in `deploy/`, installed next to `runsc` and registered as a runtime. For `create` it reads `linux.resources` of the bundle and runs `runsc --ignore-cgroups` in a transient scope of the user's systemd (`systemd-run --user --scope --collect`) with `MemoryMax`, `MemorySwapMax`, `TasksMax` and `CPUQuota`; other commands go to `runsc --ignore-cgroups` unchanged. It fails when it cannot read the bundle or set the limits, so that no sandbox runs without them. It needs `jq` and a systemd user manager. Docker does not use it. The owner chose this on 2026-12-26.

*Alternatives:* rootful Docker or Podman for sandboxes (gVisor sets the limits itself, but execution would hold a socket with root on the host); waiting for gVisor to support the cgroups of a user.

## Risks / Trade-offs

- [The limits on rootless Podman depend on a script of this project] → It fails closed, `prepare.sh` checks a limit, and `SandboxIT` tests the limits by their outcome. `--ignore-cgroups` is used nowhere but in the wrapper, which sets the limits itself.
- [A new gVisor or Podman changes what the wrapper relies on (the arguments of `create`, the bundle)] → The wrapper fails closed, and the version of `runsc` is pinned.
- [Builds get slower, as system calls and file access cost more] → About 1.5 times on the build measured. Time limits and lifetimes stay.
- [Going over the memory limit may end the whole sandbox instead of one process] → Accepted. The run then reports a lost sandbox, as today when one ends.
- [An image needs what gVisor lacks, such as io_uring or nested containers] → The README names it. There is no exception for one repository, since that would be the weaker sandbox that the spec forbids.
- [gVisor needs updates of its own] → The version is pinned in one place, and the README says how to update it.
- [Units and the wrapper need systemd] → Rootless Podman on a host without it cannot isolate; the README says so and names Docker.

## Migration Plan

1. Install the pinned `runsc` with `gvisor-bin/`, and `asf-runsc`, in `/usr/local/bin`, and `jq`. Register `asf-runsc` in the `containers.conf` of the operator.
2. Enable `asf-sandboxes.socket` and set `ASF_CONTAINER_SOCKET` in `deploy/.env` to it.
3. Run `deploy/prepare.sh`, which checks the isolation, and then `deploy/upgrade.sh`. A host without steps 1 and 2 fails at `prepare.sh`; one that skipped it gets a new execution process that refuses every sandbox.

Processes started by hand need step 1, or `ASF_SANDBOX_ISOLATION=shared-kernel`.

To go back: the old release ignores the settings and works with either socket. No data changes.
