# Tasks

## 1. Try the helper

Nothing else starts before 1.4. What is built here is thrown away, except what 1.4 writes down.

- [x] 1.1 With rootless Podman and `asf-runsc`, start an application in the background in a sandbox on an internal network, with a container beside it that forwards over one `exec -i`; verify that a page and a file of 20 MB arrive with equal checksums, that the application outlives the `exec` that started it, and record the time of 50 small requests
- [x] 1.2 From that application, try the internet, the address of the host on the internal network with a listener there, and a second sandbox; verify that none connects, or record what does and how to block it
- [x] 1.3 On the cluster of `scripts/cluster.sh`, do the same with a second container in a pod of the runtime class `asf-sandbox`; verify that the two reach each other on the loopback while the checks for "no network" still pass, and that an `exec` stays open for 30 minutes without traffic
- [x] 1.4 **(owner)** Write the results into `design.md`, adjust decision 2 and the spec, and verify that the owner agrees to go on

- [x] 1.5 **(owner)** Decide the open question of `design.md` about Podman's resolver; verify that `design.md` records the decision

Group 3 needs pull request 147 in `main`, for the `localhost` of a sandbox.

## 2. The door

- [x] 2.1 Add the frames and the command `door` to `asf-execution-egress-proxy`; verify with unit tests against a local server several requests at once, a streamed answer, an application that closes early, a frame that is too large or broken, that a request is never sent twice, that a redirect is passed on and not followed, and that the application sees the given `Host` and HTTP/1.1
- [x] 2.2 Update its `AGENTS.md`, with the frames as a contract; verify that `EgressProxyTest`, `NetworkCheckTest` and the package rules still pass

## 3. Applications in execution

- [x] 3.1 Add the purpose `PREVIEW` with port and lifetime, `startApplication` and `request` to `asf-execution-api` and `-core`; verify with unit tests of the service each outcome of a start, the limit of the lifetime, the limits of requests, and that a missing image is rejected with the name of the setting
- [x] 3.2 Add `PreviewContract` (design decision 9) to the test jar of `asf-execution-adapter-process`, and the door to `DockerRuntime`; verify that it passes with and without `ASF_SANDBOX_RUNTIME`, with and without a list of hosts, that a program in the sandbox reaches the application on `localhost` in each case, also one that follows `HTTP_PROXY`, that the door and the proxy live as long as a sandbox with a lifetime above `asf.sandbox.lifetime`, that no port is published, and that removing leaves no container and no network. Add its class to the part `isolation` of `scripts/verify.sh`, which lists its tests by name
- [ ] 3.3 Add the door to `SandboxManifests` and `KubernetesRuntime`; verify with `SandboxManifestsTest` that it holds no token and no more rights than the proxy, and that `PreviewContract` passes on the cluster of `scripts/cluster.sh`
- [x] 3.4 Add the endpoints, their client and their rules; verify with `SecurityConfigurationTest` that only the control plane may use them, and with a test over HTTP that an answer is streamed and an older execution's refusal arrives with its reason
- [x] 3.5 Update the `AGENTS.md` files of `asf-execution` and its changed submodules, which no longer list previews as planned; verify their commands run as written

## 4. Settings of repositories

- [x] 4.1 Read `preview` and `end-to-end` in the control plane, like `CoverageSettings`; verify with unit tests the defaults, and that an empty command, a port or time out of range, a `ready` that is no path and `end-to-end` without `preview` each stop the start and name the repository and the setting
- [x] 4.2 Describe them in the README ("Add a repository") and in the comment of `config/repositories.yaml`, with what an image needs for a browser; verify that the test that reads the README's settings covers the example, and that execution ignores both keys (`SandboxPropertiesTest`)

## 5. End-to-end tests as a check

- [x] 5.1 Add `END_TO_END` to `QualityCheck` and `EndToEndCheck` with its sandboxes in `CheckSandboxes`; verify with unit tests each row of design decision 4: passed, each step failing only with the change, failing without it too, an empty change, no sandbox, and the limit of the output; and with `VerificationTest` that the output is left out after a found or accepted credential and in a stage without `secrets`, whatever the order of the checks, and that the criterion appears once
- [x] 5.2 Refuse a workflow that asks for it in a repository without settings, at the start and for a project; verify with the tests of `ProjectChecks` and of the start that the repository is named
- [ ] 5.3 Hand the end of the output to the Coder as output of a machine; verify in `VerificationIT` that a change that breaks the running application returns to the Coder with that output, that the corrected one goes on, and that an accepted finding cannot replace the criterion
- [ ] 5.4 Document the check in the README with a workflow version that has it, and update the `AGENTS.md` files of `asf-quality`; verify that `WorkflowFilesTest` accepts the example

## 6. What the branch holds

- [x] 6.1 Store the head that each check of a pull request saw (migration `V6`), and add `ChangeDeliveryApi.branchChange`; verify with `CheckPullRequestTest` that the head is stored in every followed status, and with `GitWorkspaceRoundsTest` that a commit of a person is in the change, that nothing is stored for the runs of agents, and that it recognizes the commit of the delivered change, and not one that merges what people pushed
- [x] 6.2 Update the `AGENTS.md` files of `asf-change-delivery`; verify that they name the new column and method

## 7. The context of previews

- [ ] 7.1 Create `asf-preview` with `-api`, `-core` and `-persistence`, the aggregate `Preview` and its schema; verify with unit tests every transition of design decision 5, and with PostgreSQL that two starts at once make one preview, that the limit holds for simultaneous starts, and that the architecture tests cover the new modules
- [x] 7.2 Choose the version (design decision 6); verify with unit tests each row of its table, that an approval and its delivery start no new generation, a gate of a review, a gate about a specification, and a change whose digest is not that of the gate
- [ ] 7.3 Add `PreviewSweep` and the subscriptions; verify with a stand-in for execution the replacement of a version, a new version that fails, a lost sandbox, a removal that fails and is tried again, a lease that ran out, the time limit after a restart, and a merge that comes before the preview is ready
- [x] 7.4 Store the requests that left through the proxy, and map the three events in `AuditEvents`; verify with `AuditEventsTest`, and that no entry holds output of the application
- [ ] 7.5 Add `-rest-api` with its rules in `SecurityConfiguration`; verify with `FirstSliceTest` who may start, stop and read, and with `SeparationTest` that people without access get the answer for unknown work
- [ ] 7.6 Write the `AGENTS.md` files of the context, its line in the root `AGENTS.md`, and the settings in the README; verify that their commands run as written

## 8. Pages of a preview

- [ ] 8.1 Read `ASF_PREVIEW_URL` and `ASF_PREVIEW_PORT` with the rules of design decision 7; verify with tests of the start the default on one machine, no default otherwise, a pattern without `*`, hosts that are one another's parent, and the warning
- [ ] 8.2 Add the second connector; verify that no path of the API or the portal answers on it, and no address of a preview on 8080
- [ ] 8.3 Add visits: ticket, cookie and the check of each request; verify that a ticket works once and for 60 seconds, that an API token gets no ticket, that a withdrawn access, a removed user, a sign-out and a session that ended are refused at the next request, that two cookies are refused, and that every refusal is the same answer byte for byte
- [ ] 8.4 Pass requests and answers in `asf-preview-adapter-web`; verify with tests that the application gets no cookie of the factory, that `Set-Cookie` loses its `Domain`, that the policy is added to that of the application, that an upgrade gets 501, that no answer may be cached, that a service worker is refused, that the first answer of a new generation clears the storage, and that slow answers hold up neither the API nor its database connections
- [ ] 8.5 Let `SessionCookie` refuse two cookies named `asf_session`; verify in `PortalTest`

## 9. The portal

- [ ] 9.1 Add the panel to the pages of a work item and of an approval, with its types and examples; verify with the portal's tests each state, that the output of a failed start is shown as untrusted text, axe, and `PortalExamplesTest`
- [ ] 9.2 Add a preview to `PortalIT`; verify in the browser that it opens from the approval, that a script of it can neither call the API as the person, nor load from elsewhere, nor set a cookie that the portal gets, nor register a service worker, that a new version is shown after a reload, that signing out ends it, and that the address says so after it ended
- [ ] 9.3 Update `portal/AGENTS.md`; verify that `scripts/verify.sh portal` passes

## 10. Deployment

- [ ] 10.1 Publish the port in `compose.yaml` on `127.0.0.1`, pass the new settings, and describe in the README a domain of its own with wildcard name and certificate, memory for previews, and the limits for applications (CDN, WebSockets, no services); verify that `UpgradeIT` passes from the last release without a change to `deploy/.env`
- [ ] 10.2 Update `deploy/AGENTS.md`; verify that it names the second port as the only other one that is published

## 11. Whole change

- [ ] 11.1 Add `PreviewIT`: started at the gate, approved, delivered at the same address, updated by a commit of a person, kept while agents revise, removed after the merge; verify that no sandbox of it remains
- [ ] 11.2 Add one preview and one end-to-end check to `ClusterIT`; verify that `scripts/verify.sh cluster` passes
- [ ] 11.3 Extend `ContainmentIT` with an application that tries to reach the factory, the host, another sandbox and a private address; verify that it reaches none
- [ ] 11.4 Update "First slice", the modules and the mapping in `docs/requirements/project-structure-and-modules.md`; verify that previews are no longer listed as missing (`grep -rn -i "preview" docs asf-execution`)
- [ ] 11.5 Run `scripts/verify.sh all isolation cluster UpgradeIT`; verify all pass

## Workflow follow-up

- Archive the change after review, which syncs the specs.
- Run `python3 openspec/roadmap.py` after archiving.
