# Proposal

## Why

The tool gateway checks one thing: whether a role may use a tool. Calls have no rate limit and no idempotency key, the policy cannot look at arguments, results are not marked as untrusted, and the only trace is a log line.

## What Changes

- Limit calls per run.
- Let the policy decide on arguments, such as protected paths.
- Make repeated calls safe.
- Mark tool output as untrusted.
- Record every call as a `ToolInvoked` event.

## Capabilities

### New Capabilities

- `tool-governance`: limits, argument policy, idempotency and audit of tool calls

### Modified Capabilities

None.

## Impact

- **Affected:** `ToolGateway`, `McpEndpoint`; new `asf-tool-gateway-api` and `asf-tool-gateway-persistence`.
- **Roadmap phase:** 1
- **Depends on:** `authenticate-services`

## Decided

- A shell command can write to any path, so protected paths also need a check on the collected changes. `add-risk-gates` has that check: it raises the risk tier of the change instead of refusing it.
