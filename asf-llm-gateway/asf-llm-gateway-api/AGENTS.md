# asf-llm-gateway-api

Vendor-neutral contract for one model call.

## Contents

- `LlmApi`, `CompletionRequest`, `Completion`, `Turn`
- `ToolSpec`, `ToolCall`, `ToolOutput`
- `LlmException`: carries whether a retry can help

## Rules

- No vendor types here. `Completion.turn` is opaque: send it back unchanged as `Turn.assistant`, except after `TRUNCATED`.
- A `Turn` has exactly one field set, and conversations only grow.
- `CompletionRequest.attempt` names the claim of the run; without it (an older worker) the call is answered and reported without content.
- `ToolCall` arguments come from the model and are not validated.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-agent-worker-core`, `asf-llm-gateway-client`, `asf-llm-gateway-rest-api`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
