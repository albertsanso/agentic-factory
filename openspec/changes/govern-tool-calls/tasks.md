# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it.

## 1. The control plane admits and records tool calls

- [x] 1.1 Add the aggregate `ToolCall` with its decision, outcome and event, the port `ToolCallRepository`, and `AdmitToolCallCommand` and `FinishToolCallCommand` with their handlers to `asf-agent-execution-core`, update its `AGENTS.md`, and verify with new handler tests: a call under the limit is admitted, the call over it is denied with the limit in the reason, a call the gateway denied is recorded with its reason and counted, a finished key is replayed without being counted, an admitted but unfinished key answers `Unknown`, a call without a key is never replayed, counts are per attempt, a repeated finish changes nothing, and an unknown run is refused
- [x] 1.2 Add `ToolCallLedger`, its request and answer records and the event `ToolInvoked` to `asf-agent-execution-api`, the next migration of `agent_execution` (records and, apart from them, the stored results) and the repository in `persistence.toolcall`, the endpoints in `asf-agent-execution-rest-api` with `HttpToolCallLedger` in the client, the registration in `BusConfiguration`, and a rule in the control plane's `SecurityConfiguration` that allows only the tool gateway; update the `AGENTS.md` of the changed modules; and verify in `FirstSliceTest` over HTTP that admit and finish work end to end, a finish reported twice leaves one record and one `ToolInvoked`, no column holds argument or result content, and other identities are refused
- [x] 1.3 Delete the stored results of an attempt when its run finishes, fails or gives up the attempt, and add a periodic sweep that removes those left over and records unfinished calls as `unknown` with their `ToolInvoked`; update the `AGENTS.md`; and verify in `FirstSliceTest` that results are gone after each way an attempt ends, and that an unfinished call is recorded as `unknown` once

## 2. The tool gateway governs each call

- [x] 2.1 Read `limits.calls` and `rules` in `ToolPolicyFiles`, add them to `ToolPolicy`, fail at startup on a rule that names an unknown tool or argument, give the shipped coder and tester a limit of 500 and no rules, update the `AGENTS.md` of core and runtime, and verify with tests of the policy and the file reader: a matching rule denies with its name, `./` and `..` forms of a path are matched, a role without rules is decided by its list and limit, and a bad rule stops the start
- [x] 2.2 Let `ToolGateway.call` take the call ID from `CallToolCommand`, admit every call through `ToolCallLedger` with its local decision, the limit, and the digest and size of the canonical arguments, run the tool only when admitted, answer `Replay` with the stored result and `Unknown` and denials with errors written by the gateway, finish with outcome, duration, digest and size of the result and the result itself, retrying finish a few times, throw when admit fails, and drop the log line; update the `AGENTS.md`; and verify in `ToolGatewayTest` against a fake ledger every branch, a failing admit that runs nothing and throws, and a finish that succeeds on retry
- [x] 2.3 Read `_meta["asf/call-id"]` in `McpEndpoint` and pass it to `CallToolCommand`, wire `HttpToolCallLedger` in `ToolGatewayApplication` with its timeouts, update the `AGENTS.md` of the MCP server and runtime, and verify that a failing admit turns into a failed MCP request, not a tool error, with a test of the endpoint
- [x] 2.4 Wrap the text of each tool result, errors of the tool included, in `<tool-output-{nonce}>` with 128 random bits per call, leave messages written by the gateway unwrapped, add a line on untrusted output to `config/agents/coder/prompt.md` and `config/agents/tester/prompt.md`, and verify in `ToolGatewayTest` that output containing a closing tag without the nonce stays inside the marker and that two calls get different nonces

## 3. The worker sends the call ID

- [x] 3.1 Send the model's `tool_use` id as `_meta["asf/call-id"]` in `McpToolbox`, update its `AGENTS.md`, and verify in `McpToolboxTest` that the request carries the ID of the call, and that a repeated request carries the same one

## 4. End to end

- [x] 4.1 Adapt `FakeClaude` and any assertion in `asf-e2e-tests` that matches tool output to the marker, and verify in `DeliveryIT` that a delivered intent leaves one `ToolInvoked` per tool call of the Coder and the Tester, with outcomes and no content
- [x] 4.2 Verify in `DeliveryIT` that a run whose role has a low limit gets the limit error and that further calls run nothing, and that while the control plane is stopped no tool runs and the run then goes to another attempt, which delivers it
- [x] 4.3 Verify in `DeliveryIT` that a tool call repeated with the same ID by a direct MCP request returns the first result and runs nothing, as the sandbox shows

## 5. Documentation

- [x] 5.1 Describe in the README the limit and argument rules of `tools.yaml` with an example, what a tool-call record holds and what it leaves out, the marker, and the order of the upgrade from the design; and verify that the example parses with `ToolPolicyFiles`
- [x] 5.2 Update `asf-tool-gateway/AGENTS.md` and the root `AGENTS.md` (no `-api` or `-persistence` planned for the tool gateway; rate limits, idempotency keys and audit events present), `asf-agent-execution/AGENTS.md` for tool calls, and `docs/requirements/project-structure-and-modules.md` where it places tool-call state or `ToolInvoked` in the tool gateway; and verify with `grep` that no document still does, apart from the original overview

## 6. Final check

- [x] 6.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass

## Workflow follow-up

- Archive the change after review and sync `tool-governance` into `openspec/specs/`.
- `record-audit-trail` can then build on `ToolInvoked`; `connect-external-mcp-tools` on the argument rules and idempotency keys.
