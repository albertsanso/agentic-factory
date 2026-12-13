# asf-llm-gateway-rest-api

HTTP endpoint of the gateway.

## Contents

- `CompletionController`: `POST /completions`

## Rules

- A retryable failure answers 503, any other 502. Keep `asf-llm-gateway-client` in step.

## Dependencies

- Uses: `asf-llm-gateway-api`
- Used by: `asf-llm-gateway-runtime`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
