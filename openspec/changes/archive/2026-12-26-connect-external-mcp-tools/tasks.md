# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. A new endpoint needs a rule in `SecurityConfiguration` and a row in `FirstSliceTest`; an answer that the portal reads needs its example and a row in `PortalExamplesTest`. Each group leaves `scripts/verify.sh all` green and can be merged alone. No tool can be approved before group 3, so nothing leaves the factory earlier.

## 1. Close the gaps first

- [x] 1.1 Add `ExternalToolName` to `asf-tool-gateway-api`: joins and splits `<server>__<tool>`, and says whether a name is external. Verify in a unit test valid and refused names, 64 and 65 characters, a tool with `__` in its own name, and that no tool of `ToolCatalogue` counts as external.
- [x] 1.2 Keep placeholders in the arguments of external calls (`CompleteConversationCommandHandler`). Verify that one answer with `edit_file` and `docs__search`, both quoting the same placeholder, restores it in the first only, also inside a nested list, and that the transcript is as before.
- [x] 1.3 Let `ArgumentRule` look into lists and objects. Verify a denied value in a list, in a nested object and as a number, a path with `..` in a list, and that rules on plain texts decide as before.

## 2. The registry in the control plane

- [x] 2.1 Read and check `config/tool-servers.yaml` in the control plane, and ship it without servers. Verify a missing file, an unknown key, a bad name, a missing `repositories`, an unknown repository, and `http` with a credential on another host and on loopback.
- [x] 2.2 Add the aggregate `ExternalTool`, its port, `V27__external_tool.sql` and the persistence. Verify in unit tests each state (waiting, offered, changed, changed back, withdrawn, approved again), and against PostgreSQL two observations at once and a digest that arrives with other content, which is refused.
- [x] 2.3 Add `ObserveToolServerCommand` with `PUT /tool-servers/{server}/observation`, and the definition by digest, for the tool gateway only, with their HTTP client. Verify that a repeated observation records one event, that an unknown server or a tool that is not configured is refused, and that a problem leaves the tools as they were.
- [x] 2.4 Add the approval, the withdrawal and `GET /external-tools`. Verify in the handler tests every refusal of decision 7 with its reason, and in `FirstSliceTest` each role, an operator with and without `security`, and that services are refused.
- [x] 2.5 Add the three events with their journal entries. Verify in `AuditEventsTest` that no entry holds a description, a schema or a reason.
- [x] 2.6 Give `AgentDefinitionCheck` and the choices of the agent console the configured tools. Verify a definition with a tool that waits, one that is not configured, a rule on it with an unknown argument, and that a portal version with an added external tool waits for a second operator.
- [x] 2.7 Add `externalTools` to `RunGrant`. Verify in the handler test each reason for withholding, another repository, a trial, a replay, a proposal, and a rule on an argument that the schema lacks; and that a grant without external tools makes no further query and is read by the client of the previous release.

## 3. The tool gateway

- [x] 3.1 Add `asf-tool-gateway-adapter-mcp` with the client of decision 8. Verify against an MCP server in the test: pages of tools, text, structured and image content, a long result, an answer above 2 MB, a timeout, a lost session, a redirect that is not followed, a credential that the server repeats in an answer and in an error, and that the request holds no trace header, no `_meta` and no ID of the run.
- [x] 3.2 Read servers and credentials in the runtime. Verify that a missing credential file stops the start and names the server, and that no log line at any level holds the credential.
- [x] 3.3 Observe the servers every 60 seconds and report. Verify a server that is down at the start (the gateway is ready), one that comes back, a hanging one that does not delay the others, and that no server means no timer.
- [x] 3.4 Let `ToolGateway` decide about external calls before `admit`: granted, size, rules, fresh digest. Verify with a fake ledger that each denial is recorded and sends nothing, that a repeated call ID gets its first answer after a withdrawal, and that a changed digest is reported. The check of built-in tools against `ToolCatalogue` stays.
- [x] 3.5 Register external tools in `McpEndpoint` from the grant. Verify in `RunPolicyTest` two runs with different grants at once, a withheld tool that is hidden and answers a call with `isError`, the same after a restart, and calls of one run while the definition is exchanged for another, which must fail without the lock.

## 4. People see it

- [x] 4.1 Name waiting and changed tools in `GET /agent-decisions`, and show them under *Needs you* of the dashboard. Verify one that is approved meanwhile and one whose server cannot be reached.
- [x] 4.2 Show in the agent console which external tools of a version are withheld and why, and offer configured ones in the form. Verify with axe, at 360 pixels, and with a description that holds HTML.
- [x] 4.3 Write the README section: configure a server, read and approve a tool, add it to an agent version, what a change does, withdrawing, what leaves the factory and what cannot be prevented, and a read-only credential. Verify that `ReadmeChecksTest` passes.

## 5. Deployment

- [x] 5.1 Mount the file, copy the credentials in `prepare.sh` and add `deploy/compose.tool-servers.yaml`. Verify in `UpgradeIT` that only the tool gateway has a credential, that it cannot reach the internet by default, that it reaches a server with the additional file, and that workers cannot in either case.
- [x] 5.2 Extend `UpgradeIT`: work of the previous release continues after the upgrade, and the way back of the migration plan works.

## 6. Final check

- [x] 6.1 Add `ExternalToolsIT` to the end-to-end tests, with an MCP server in the test and `FakeClaude`: configure, see, approve, call, change the description during a run, call again and get the error, finish the run, approve the change. Verify that a secret in the repository reaches the server as a placeholder, and that the credential is in no transcript, log, artifact or sandbox.
- [x] 6.2 Update the root `AGENTS.md`, `asf-tool-gateway/AGENTS.md` (*Planned but not present yet*), and *First slice* in `docs/requirements/project-structure-and-modules.md`. Verify that the links lead somewhere.
- [x] 6.3 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [ ] 6.4 **(owner)** Connect a real server with a read-only credential, approve one tool and let a real agent use it. Verify that the transcript shows a useful answer, and that the log of the server shows nothing but the call.
  Trial of 26 December 2026, with the MCP project's `server-everything` 2.5.1 on this machine and `claude-opus-5-5`: a security approver approved `get-sum`, the Analyst called it with 17 and 25 and put the answer, 42, into its specification ($0.03, two model calls). The transcript shows the call and the result. The server got one `tools/call` with only the name and the arguments, besides the connection setup and the gateway's `tools/list` checks. **Still open:** the server takes no credential, so no read-only credential was tried.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
- `respond-to-incidents` needs tools that write. It has to say who approves an action and how a repeated attempt does not repeat it.
