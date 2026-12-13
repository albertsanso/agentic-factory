# asf-llm-gateway-rest-api

HTTP endpoint of the gateway.

## Contents

- `CompletionController`: `POST /completions`
- `Contract`: translates between `api` and the domain

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- A retryable failure answers 503, any other 502. Keep `asf-llm-gateway-client` in step.

## Dependencies

- Uses: `asf-llm-gateway-api`, `asf-llm-gateway-core`, `commons-core`
- Used by: `asf-llm-gateway-runtime`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
