# asf-llm-gateway-client

HTTP implementation of `LlmApi`, used by the agent worker.

## Contents

- `HttpLlmClient`

## Rules

- Transport only. 503 and an unreachable gateway become a retryable `LlmException`.

## Dependencies

- Uses: `asf-llm-gateway-api`
- Used by: `asf-agent-worker-runtime`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
