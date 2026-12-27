# Design

## Context

See proposal.md for the motivation. What shapes the approach:

- A sandbox runs `sleep`; everything enters as a command with standard input through `ContainerRuntime`. Without a list of hosts it has no network at all. With one, it is alone with its proxy on an internal network (container tool), or behind network policies (cluster).
- `CoverageCheck` already builds a change in a sandbox of the repository, from settings that only the control plane reads, and tells "fails only with the change" (criterion not met) from "fails without it too" (blocked).
- The control plane has the only database, the only knowledge of who may see a work item, and the only published port. The execution process holds the container socket or the credentials of the cluster.
- The portal has a session cookie `asf_session` (`SameSite=Strict`, host only), and needs the header `X-Asf-Portal` for everything that changes something.
- The factory learns what people pushed to a pull request only when feedback starts a round (`Workspace.importBranch`). `RunApi.changes` holds what agents left or what was imported.

The owner decided on 2026-12-27: previews start on demand; end-to-end tests run before the approval; an application is one start command, without companion services; both platforms.

The helper of decision 2 is the assumption that everything else rests on. It was tried on 2026-12-27, before anything was built: it works on both platforms, and the network of the container tool was not closed enough (see "What the trial showed").

## Goals / Non-Goals

**Goals:**

- One recipe to run an application, used by the check and by previews.
- No published port, no new credential, and no process with new privileges.
- Whatever the application answers is data for the factory, and is never parsed as HTTP by the control plane.

**Non-Goals:**

- Load, availability or speed fit for anything but a few people who look at a change.
- Keeping data between versions, or seeding it. The start command can do that.
- Protecting a person who types a real password into a page that agents wrote.

## Decisions

### 1. The settings of an application belong to the operator

```yaml
my-service:
  url: ...
  preview:
    build: [mvn, -q, -o, package, -DskipTests]   # optional; at most 10 minutes
    start: [java, -jar, target/app.jar]
    port: 8080                                    # on all addresses, not only the loopback
    ready: /health                                # any answer below 400
    start-timeout: 2m                             # the default; at most 5m
  end-to-end:
    command: [npx, playwright, test]              # at most 10 minutes; needs "preview"
```

They are in `config/repositories.yaml` like `coverage`, are read by the control plane alone, and a mistake stops its start. Commands are lists and pass through no shell. A file of the repository could be changed by the change itself, which would then choose what is tested.

`build` is apart from `start` so that a build that fails is not reported as an application that is slow.

### 2. A helper beside the sandbox carries requests, over one `exec`

A sandbox with the new purpose `PREVIEW` gets a helper, the *door*: a second command of the jar in `asf/egress-proxy`, hardened like the proxy and with 96 MB of memory. Execution keeps one `exec -i` into it for each preview. Over it go frames with a number: a request (method, path, headers, body), and for its answer a head, parts of the body, and an end or an error. The door makes the HTTP request to the application.

| | Container tool | Cluster |
| --- | --- | --- |
| Where the door is | A container of its own on the internal network of the sandbox | A second container of the pod |
| How it reaches the application | The address of the sandbox | The loopback of the pod |
| Network of a sandbox without a list of hosts | An internal network with nothing but the door, instead of none | None, with the runtime class `asf-sandbox` and its checks as today |
| With a list of hosts | The network that is there for the proxy | The runtime class and policies that are there for the proxy |
| The door's user | Its own, as the proxy | Its own, not that of the sandbox: the containers share their processes |

With the container tool an internal network alone does not keep the application from the host (see the trial). So every internal network of a sandbox, also the one of a proxy, is made so:

- without the host's address on it: Podman `--disable-dns`, Docker `--opt com.docker.network.bridge.gateway_mode_ipv4=isolated`. Nothing on such a network is addressed by name: the door gets the address of the sandbox, and the sandbox that of its proxy.
- with IPv6 off in the sandbox (`--sysctl net.ipv6.conf.all.disable_ipv6=1`), as the link-local address of the bridge answers otherwise. A sandbox with gVisor and no network has no IPv6 today either.

The sandboxes of agents whose repositories list hosts had the same path. The change `close-sandbox-network-gateway` closed it, on a cluster with a setting of the nodes, and left the resolver of Podman in the deployment; this change builds the network of a preview the same way. The owner agreed on 2026-12-27 to go on with this.

In the deployment the IPv4 address stays, as Podman's Docker API ignores the option (design decision 3 of that change). What answers there is Podman's resolver, in Podman's network namespace. For repositories without a list of hosts this is new: their sandboxes have no network today. See "Open question".

The two containers cannot share the network of the sandbox instead, as they do in a pod: with gVisor and Podman a second container that joins it does not reach the application (tried).

The end-to-end tests reach the application on `localhost`. Pull request 147 makes that work in every sandbox: with a list of hosts by `NO_PROXY`, and without a network by a loopback that `asf-runsc` sets up.

The door speaks HTTP/1.1 only, follows no redirect and sends the `Host` that it is given; the HTTP client of Java by default asks for HTTP/2 and refuses to set `Host`.

No port is published, and no network policy lets anything in. A door that is taken over by the application can only answer in the name of that application, which it could do anyway; execution limits the size of each frame and closes the connection on one that it cannot read.

If the `exec` breaks, open requests fail and the next one opens a new `exec`. A request is never repeated: it may have changed something.

*Alternatives:*

- *`port-forward` and a published port.* Two mechanisms, a port on the host that every local process reaches, and on the cluster a further right for the account of execution.
- *One `exec` for each request.* Simple, but a page with fifty files would start fifty Java processes.
- *An ingress on the cluster.* Opens the namespace to the network, needs a controller, and does not exist for local containers.
- *A tool inside the sandbox.* Images need only Git, a shell and `tar`, and the application could replace it.

### 3. Execution runs the application, and knows nothing about previews

`SandboxApi` gets three things, for sandboxes of the purpose `PREVIEW`, which only the control plane may create:

- `SandboxSpec` names the port and the lifetime, which execution limits to `asf.sandbox.max-preview-lifetime` (24h). Door, proxy and deadline of the pod follow it, not `asf.sandbox.lifetime` (2h), which is what they are made from today.
- `startApplication(id, start, ready, timeout)` starts the command in the background with its output in a file of `/tmp`, limited to 1 MB, and asks through the door until it is ready. It answers `READY`, `ENDED` with the exit code, or `NOT_READY`, each with the end of the output.
- `request(id, request)` passes one request and streams its answer. A body of a request has at most 20 MB, an answer that says nothing for 60 seconds ends, and a sandbox has at most 16 open requests.

The code is the package `preview` of `asf-execution-core` that the module structure foresees. Without an image for the door, creating such a sandbox is `REJECTED` with the name of the setting (`ASF_SANDBOX_EGRESS_PROXY_IMAGE`); the process itself starts, as before.

### 4. The check `end-to-end` follows the check of coverage

`EndToEndCheck` in `asf-quality-core` covers the new `QualityCheck.END_TO_END`. It creates a `PREVIEW` sandbox with the change, runs `build`, starts the application and runs the command of the tests **in the same sandbox**, against `localhost`. So the tests need no way in, and the browser that they use is in the image of the repository.

- If a step fails, the same steps run once on the base commit. If they fail there too, the check is broken and the work item is blocked; otherwise the criterion is not met. The run on the base commit happens only after a failure, so the usual case costs one run.
- The result is a `Criterion` and no `Finding`, like `coverage-gain`, so nobody can accept it. The end of the output (at most 10,000 characters) goes into the check report as output of a machine.
- That output is shown only if the check `secrets` ran in the same verification and found nothing, accepted findings included: the application may print what the scan must not repeat. A check does not see the results of others, so it returns the output apart from its criterion, and `Verifier` decides once all have run. A stage without `secrets` gets the step and exit code only.
- `Verifier` names the checks without findings in a list, which `END_TO_END` joins. Otherwise it would also count as "no open finding".
- `CheckSandboxes` names both sandboxes, so that a lost attempt is cleaned up as today. Requests to other hosts are listed in the check report.

No shipped workflow gets the check. Every repository would need the settings or the factory would not start. The README shows a version of a workflow with it, in the `exit` of `test`.

*Alternative:* running the tests against the preview that people see. Tests change data, and a preview exists only when somebody asked for it.

### 5. A context of its own holds previews

`asf-preview` has the modules `-api` (events), `-core`, `-persistence` (schema `preview`), `-rest-api` and `-adapter-web` (decision 7). Change delivery begins only after the approval, and execution has no database, so neither can own something that starts at a gate and must survive a restart.

The aggregate `Preview` holds the work item, who started it, the end of its time, and the *generations*: one for each version, with the digest of the change, its sandbox and its state. A partial unique index allows one preview of a work item that has not ended.

```
            start                 ready
  (none) ----------> STARTING ------------> RUNNING ---+
                        |                    |    ^    | new version: next generation
                        | not ready          |    +----+
                        v                    v
                      FAILED              ENDING --> ENDED
                        |                    ^
                        +---- sandbox removed, address says why
```

`PreviewSweep` of the control plane, built like `VerificationSweep`, claims what is due with a lease and does the slow work on its own threads: start a generation, compare versions, drain the records of the proxy, end what is over its time or whose work ended, remove sandboxes until that succeeds. Handlers of `PullRequestMerged`, `PullRequestClosed`, `WorkItemCancelled` and `WorkItemDone` only mark the preview. The sweep looks at the work item as well, so an event that arrives before the preview exists loses nothing.

The ID of a sandbox follows from the preview and the generation, as for checks, so a crash cannot leave one that nobody knows. Its lifetime is what is left of the time limit plus a few minutes, so it also ends without the factory.

Settings: `ASF_PREVIEW_LIFETIME` (4h), `ASF_PREVIEW_MAX` (2, counted under a lock). A preview cannot be prolonged, since the lifetime of a sandbox is fixed at its start; a person starts it again.

### 6. Which version a preview shows

| Status of the work item | Version |
| --- | --- |
| `AWAITING_APPROVAL`, at a gate about the change | `RunApi.changes`, which must have the digest that the gate shows |
| `IN_REVIEW` | What the branch of the pull request holds |
| `IN_PROGRESS`, `DELIVERING`, `PAUSED` or `BLOCKED`, after one of these | A running preview keeps its version; a start is refused |
| `RECEIVED`, or the others before any change was offered | A start is refused |
| `DONE`, `CANCELLED` | The preview ends; a start is refused |

For the branch, each check of a pull request also stores the head that it saw (`Follow`, one new column), and `ChangeDeliveryApi.branchChange(workItem)` imports that head with the existing `Workspace.importBranch`, without a conflict merge. So a commit of a person shows after the next check, two minutes by default, plus the start. It stores nothing for the runs of agents. Reviews of pull requests of people are left out, as their workflow does not result in a change, also where it has a gate. Until the first check of a pull request the head is the commit that the factory pushed.

The approval itself must not restart a preview. The same change has another digest once it is read from the branch, as Git may shorten object names differently. So `branchChange` also says whether the head is the commit that the factory made of the delivered change, without a merge of what people pushed; then the version is the one that the gate showed.

A new generation starts while the old one still answers, and takes over once it is ready; then the old one is removed. For that moment a preview needs memory twice. If the new one fails, the old one is removed as well: showing an old version to somebody who approves a new one is worse than showing none.

### 7. The control plane serves previews, on a port and names of their own

`asf-preview-adapter-web` answers on a second connector (8085, `ASF_PREVIEW_PORT`). A request on this port reaches only this adapter, and one on 8080 never does. Only the server library reads HTTP of the browser, and what goes to execution is built anew from its parts, so nothing can be smuggled through.

**Address.** `ASF_PREVIEW_URL` is a pattern such as `https://*.preview.example.net`; `*` becomes `p-` and the ID of the work item. So the address stays the same over versions and previews, and each work item is an origin of its own. If `ASF_PUBLIC_URL` is empty or on this machine, the default is `http://*.preview.localhost:8085`, which browsers resolve to this machine by themselves. Otherwise there is no default, and starting a preview is refused with the name of the setting. TLS ends where it ends for the portal.

**A domain apart from the portal's.** A script can set a cookie for a parent domain, so a preview below the portal's domain could plant a session there. The start is refused if one host is the other or lies above or below it, and warns if they share more than the last label, as no rule tells `example.com` from `co.uk`. `SessionCookie` also refuses a request with two cookies named `asf_session`.

**Access.**

1. `POST /work-items/{id}/preview/visits`, with the rules of the portal and `ProjectSeparation`, returns an address with a ticket: a random value, stored as a hash, for one use within 60 seconds. It needs a session of the portal, not an API token, and all three roles may ask.
2. `GET /.asf-preview/enter?ticket=…` on the address of the preview trades it for the cookie `asf_preview` (`HttpOnly`, `SameSite=Lax`, host only, `Secure` with https) and redirects to `/`.
3. Every request looks up the visit, the session that it came from, the person and their access to the project. So signing out, a session that ends and a new password end the visit too. With https the cookie is named `__Host-asf_preview`, which no other host can set; a request with two of them is refused. Everything else, also an address without a preview, gets the same page.

**Requests.** The cookie `asf_preview` and headers of the connection are taken out. The application sees the host of the preview, and `X-Forwarded-Proto`. An upgrade of the connection is answered with 501.

**Answers.** `Set-Cookie` loses its `Domain`, and one named like a cookie of the factory is dropped. A further `Content-Security-Policy` is added: only its own origin, `data:` and `blob:`, with inline scripts and `eval`, no frames around it, forms only to itself. Browsers apply it besides that of the application, so a page can neither load from nor send requests to the network of the person who looks. It does not cover everything: a script can still send the browser to another address, with data in it, and WebRTC is not covered by every browser. What a page knows is what the application holds, and what the person typed.

**Nothing old in the browser.** The address stays the same over versions, so the browser could show an old one to somebody who approves a new one. Answers get `Cache-Control: no-store`. A request with the header `Service-Worker` is refused, as a service worker would answer without asking the factory, even after the preview ended. The first answer of each generation to a visit has `Clear-Site-Data: "cache", "storage"`.

**Previews among themselves.** A script can set a cookie for the parent domain, which other previews then receive; taking `Domain` out of `Set-Cookie` does not prevent that. It gives no access to anything, and one application of agents can disturb another in the browser of one person.

*Alternatives:*

- *A path below the portal.* The page would be of the origin of the portal and could act as the person.
- *A sixth process.* Cleaner, but it would have to ask the control plane about each request, and it adds a key, an image and a step to every upgrade. The adapter is a module without state, so it can move later.
- *Execution serves the pages.* The process with the container socket would face browsers.

### 8. What people see

- `POST /work-items/{id}/preview` starts, `DELETE` stops (both requesters and operators), `GET` shows the state (auditors too). All are below `/work-items/{id}`, so `ProjectSeparation` covers them.
- In the portal the page of a work item and that of an approval get a panel: start, open, stop, the version, the time that is left, and the output of a failed start through `Untrusted`. It says that agents wrote the application and that nobody should enter a real password there.
- The description of a pull request stays as it is: it already links the work item, and a preview does not exist until somebody starts it.
- `PreviewStarted`, `PreviewVersionShown` and `PreviewEnded` become entries of the audit journal, without output of the application.

### 9. Tests

- `PreviewContract` joins the contracts in the test jar of `asf-execution-adapter-process`, for both adapters: start, ready, an application that ends, a slow and a large answer, many requests at once, a door that is killed, removal, and what the application must not reach.
- `PreviewIT` (`asf-e2e-tests`) goes from an intent over the gate and the pull request to the merge, with `FakeGitHub`, and `ClusterIT` gets one case. `PortalIT` opens a preview in a real browser and tries to act on the API from a page of it: cookies and policies of browsers are tested in a browser.

## Risks / Trade-offs

- [The door does not work as assumed under gVisor or `kind`] → Group 1 tries it before anything is built.
- [With the container tool a preview has an internal network where a sandbox has none] → Made without the host's address and used without IPv6 (decision 2). The contract tests that the application reaches neither the host, by IPv4 or link-local, nor another sandbox.
- [Docker was not tried] → Its option is taken from its documentation. The contract runs with Docker in CI; if the option is not there or not enough, the start must check from inside the sandbox like the cluster does.
- [A process that a broken `exec` ends stays as a defunct entry in a pod] → Seen once; it holds no memory and ends with the sandbox.
- [Two previews take the memory of two agents, and more while a version is replaced] → On demand, a limit of 2, four hours, and the README says to count them when choosing the number of workers.
- [The control plane passes on bytes of generated code] → It reads frames of its own format, never HTTP of the application; sizes, times and numbers of requests are limited (16 open ones for each preview). The threads are virtual, so a slow answer holds none of the API; it must not hold a database connection either.
- [A page that agents wrote imitates a login] → Its own origin and a clear notice in the portal; no technical protection.
- [Applications that load fonts or scripts from a CDN look broken] → Documented. A list of hosts can follow when somebody needs it.
- [Flaky end-to-end tests cost rework rounds] → The run on the base commit catches only those that fail there too. The check is a choice of each workflow, and the README says so.
- [An end-to-end check can take 25 minutes, twice after a failure, and only two verifications run at a time] → `ASF_VERIFICATION_PARALLELISM` exists; the README says to raise it with this check, and to count the memory.
- [An application that did not start before is repaired by the change, but only partly] → The base commit fails too, so the work item is blocked instead of returned. A person decides with the output at hand.
- [Two origins below `localhost` are not apart in every browser as they are with real names] → `PortalIT` tests the default address; Safari may not resolve such names, which the README says.

## What the trial showed

Tried on 2026-12-27 with a throwaway application, door and driver in Java and Python: rootless Podman 5.7.0 with `asf-runsc` (gVisor 20261214.0), and the cluster of `scripts/cluster.sh`, which with rootless Podman sets no limits of pods. Docker was not there.

**The door works.** The application was started by an `exec` that returned, and went on. Page and file of 20 MB arrived with equal checksums, and a new `exec` served after one was killed. No port was published.

| | Podman | `kind` |
| --- | --- | --- |
| First request, with the `exec` and the start of the JVM | 0.34 s | 0.50 s |
| File of 20 MB | 0.15 s | 0.57 s |
| 50 small requests, one after another | 0.05 s | 0.10 s |
| 50 small requests at once | 0.02 s | 0.03 s |
| Memory of the door (limit 96 MB, `-Xmx48m`) | 59 MB | not measured |

**The cluster is closed.** In a pod of `asf-sandbox` with two containers, each sees the loopback only and reaches the other on it; the check for "no network" passes in both. The application, under its own user, can neither signal the door nor read its files or environment. An `exec` without traffic for 31 minutes answered the next request.

**The container tool was not**, on an internal network as `DockerRuntime` makes it for a proxy:

| From the application | Internal network | Without DNS, IPv6 off |
| --- | --- | --- |
| Internet, LAN, processes of the host | no | no |
| Another sandbox, on its own network | no | no |
| Names outside the network | not resolved | not resolved |
| The address of the gateway, IPv4 | **connects** | no |
| The link-local address of the bridge | **connects** (gVisor) | no |

What answers there with rootless Podman is what listens in the network namespace of Podman, not on the host. With a rootful engine that namespace is the host's, so its services that listen on all addresses would answer. `--disable-dns` alone leaves the link-local address open. The check for "no network" passed on every setup, so it does not find this.

Tried again the same day with Podman and `asf-runsc`, for the questions that decision 2 had left:

| | Without gVisor | With gVisor |
| --- | --- | --- |
| Application reaches its own `localhost`, `--network none` | yes | **no** |
| The same on a bridge network, with and without IPv6 | not tried | yes |
| Second container in the network of the first, `--network none` | yes | **no** |

A pod of Podman was not tried; the Docker client has none. Pull request 147 fixes the first row; the third was not tried again with it.

## Open question

**(owner)** Is Podman's resolver, which the deployment leaves reachable from every preview and end-to-end check, accepted here as it was on 2026-12-27 for repositories with a list of hosts? Recommended: yes. It answers only about the sandbox's own network and did not resolve other names in the trial. Otherwise execution must make the network through Podman's own API, for both changes.

## Migration Plan

1. The schema `preview` and the new column of change delivery are added at the start; nothing is rewritten. The port 8085 is published by Compose on `127.0.0.1` only, like the API.
2. `upgrade.sh` replaces the control plane and execution together. Where they are upgraded apart, an older execution refuses the unknown purpose, and a preview fails with that reason. Images are built anew, as the door is in `asf/egress-proxy`; on a cluster it must be pushed.
3. To go back, stop all previews and install the older release. Sandboxes that remain end by themselves. A workflow version with `end-to-end` must be taken out first, as the older release does not know the check.
