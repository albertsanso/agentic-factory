# Proposal

## Why

The tool gateway checks one thing: whether a role may use a tool. Calls have no rate limit and no idempotency key, the policy cannot look at arguments, results are not marked as untrusted, and the only trace is a log line.

## What Changes

- Limit calls per run attempt.
- Let the policy decide on arguments, by rules in each role's `tools.yaml`.
- Make repeated calls safe.
- Mark tool output as untrusted.
- Record every call, with metadata only, as a `ToolInvoked` event.

## Capabilities

### New Capabilities

- `tool-governance`: limits, argument policy, idempotency and audit of tool calls

### Modified Capabilities

None.

## Impact

- **Affected:**
  - `asf-tool-gateway`: `ToolGateway`, `CallToolCommand`, `McpEndpoint`, `ToolPolicyFiles` (limits and argument rules).
  - `asf-agent-execution`: a `ToolCall` aggregate, its table and endpoint, `ToolCallLedger` and `ToolInvoked` in the api, an HTTP client. The control plane's `SecurityConfiguration` allows the tool gateway to call it.
  - `asf-agent-worker`: `McpToolbox` sends the model's call ID.
  - `config/agents/<role>/`: a call limit in `tools.yaml`, and a line on untrusted output in `prompt.md`.
- **Roadmap phase:** 1
- **Depends on:** `authenticate-services`

## Decided

- A shell command can write to any path, so protected paths also need a check on the collected changes. `add-risk-gates` has that check: it raises the risk tier of the change instead of refusing it.
- The control plane holds the state of tool calls, in agent-execution; the tool gateway stays stateless. See design.md.
- Records hold metadata only, no content of arguments or results.
- Argument rules are generic; the shipped roles have none.
