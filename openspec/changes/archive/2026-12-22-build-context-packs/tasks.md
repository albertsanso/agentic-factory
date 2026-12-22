# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it, and update those `AGENTS.md` files in the same task. Each group leaves `./mvnw verify` green and can be merged alone: no run gets a pack before group 4 ships the agent versions that ask for one.

## 1. The control plane holds the setting and the record

- [x] 1.1 Add `context.tokens` to `agent.yaml` (`AgentCatalogue`, `AgentVersion`, the next migration of `agent_execution`), 0 when absent, and hand it to the tool gateway in `RunGrant`; and verify in the tests of `AgentCatalogue` and in `AgentPublicationTest` that a value that is no whole number from 1,000 to 50,000 stops the start naming the folder, that the published versions are not seen as changed, and in a grant test that the limit of the run's own version arrives
- [x] 1.2 Add the context pack record to `asf-agent-execution`: the contract in `-api`, a command to record and a query to find, the table `context_pack` with its repository in `persistence.contextpack`, the endpoint for the tool gateway with its client, and the registration in `BusConfiguration`; and verify in `FirstSliceTest` over HTTP that a pack reported twice leaves one record, that a missing pack is recorded with its reason, that an attempt that has ended is refused, and that no column holds content
- [x] 1.3 Add `GET /work-items/{id}/context-packs` with its rule in `SecurityConfiguration`; and verify in `FirstSliceTest` that operators and auditors get the parts of each attempt, that a requester and the processes are refused, and that the record is still there after the transcripts have expired

## 2. The tool gateway builds the pack

- [x] 2.1 Add to `asf-tool-gateway-core` the selection as plain logic on a list of tracked files, the paths of the change and the text of the task (design, decision 4); and verify with unit tests each scenario of "Context is ranked for the task", the choice between `AGENTS.md` and `CLAUDE.md`, a file name that occurs too often, a repository without any of the files, and that the same input gives the same order
- [x] 2.2 Add the cut to the limit, the list of files left out and the marker (decisions 5 and 6); and verify with unit tests each scenario of "Context fits a limit", that no pack exceeds its limit by the estimate, also with text outside ASCII, and that content with a closing tag stays inside the marker
- [x] 2.3 Add an outbound port for reading the repository of a run and implement it in `asf-tool-gateway-adapter-sandbox` through `Workspace`, on Git objects of `HEAD` only, with its time limit; and verify in a test against a real sandbox that a staged change to `AGENTS.md` does not show in the content but in the paths, that a symbolic link is skipped, that names with spaces and other characters outside ASCII are read, and that the working tree and the index are unchanged afterwards
- [x] 2.4 Add `BuildContextPackCommand` with its handler, which reads, selects, records and answers, and does not touch the sandbox for a grant without a limit; and verify with handler tests every row of the table of failures in the design, and that nothing is answered when the record fails
- [x] 2.5 Serve the MCP prompt `context-pack` in `McpEndpoint` and wire it in `ToolGatewayApplication`; and verify in a test of the endpoint that it needs a live run token, that it is not among the tools, that it leaves the count of tool calls as it was, and that a failure of the control plane is a failed request

## 3. The worker puts it in the first prompt

- [x] 3.1 Add the pack to `Toolbox.Session` and ask for it in `McpToolbox` if the server announces prompts; and verify in `McpToolboxTest` with a server without prompts, an empty answer, a pack, and a failed request that becomes `ToolsUnavailableException`
- [x] 3.2 Place the pack in `Agent.prompt` after the task and before the earlier reports, and repeat it after a compaction; and verify in `AgentTest` the order, that a run without a pack sends the same prompt as before, that a shortened conversation gets the same pack without asking again, and that no model call is made when the request fails

## 4. Turn it on

- [x] 4.1 Ship `coder` and `tester` 1.2.0 and `reviewer` and `security` 1.1.0 with `context: { tokens: 8000 }` and prompts that say what the pack is and how far to follow it (decision 6); and verify that `AgentFilesTest` publishes them and that the earlier folders are unchanged
- [x] 4.2 Verify in `DeliveryIT`, with a repository that has standards in the root and in a module: all four agents get the pack in their first prompt, a Coder that edits `AGENTS.md` leaves the pack of the Reviewer unchanged but for the note, a secret in a standards file reaches `FakeClaude` as a placeholder, and the records name the commit of the sandbox
- [x] 4.3 Verify in `WorkflowVersionsIT` or `UpgradeIT` that a work item that started with the earlier agent versions finishes without a pack
- [x] 4.4 Describe in the README the setting, what a pack holds, which files a team should write, the record and its endpoint, and the upgrade with the way back; update "First slice" in `docs/requirements/project-structure-and-modules.md`, which says that there are no context packs, and its phase 2 plans for `asf-knowledge`; and verify that the example of `agent.yaml` parses with the reader of the control plane

## 5. Final check

- [x] 5.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass
- [x] 5.2 Write down in `docs/verification.md` how to compare two agent versions from their transcripts and usage: tool calls and input tokens before the first edit of the Coder and the Tester, and in all for the Reviewer and the Security agent; and verify the steps on the transcripts of a run with `FakeClaude`
- [ ] 5.3 **(owner)** Run the same three intents on a real repository with and without the pack, with the real Claude API, which is billed; and verify that `docs/verification.md` holds both results and a decision: keep the pack, change its limit, or turn it off, and whether an index of code is worth a change

## Workflow follow-up

- Archive the change after review and sync `context-packs` and `agent-registry` into `openspec/specs/`.
- Lessons from earlier work items and an index of code can then be proposed as changes of their own, if the measurement supports them.
