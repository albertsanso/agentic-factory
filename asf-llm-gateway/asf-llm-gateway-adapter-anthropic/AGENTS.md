# asf-llm-gateway-adapter-anthropic

Calls Claude through the Anthropic Java SDK.

## Contents

- `AnthropicModelProvider`: implements `ModelProvider`

## Rules

- The only place that maps to vendor types (the runtime creates the client).
- Answers are streamed, the conversation is cached, and a refused request can fall back to another Claude model (beta). Thinking and tool calls before a fallback point are dropped.
- Logs the model and token counts of each run; never log content or credentials.

## Dependencies

- Uses: `asf-llm-gateway-core`
- Used by: `asf-llm-gateway-runtime`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
