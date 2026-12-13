# asf-llm-gateway-core

Chooses the model for a request.

## Contents

- `LlmGateway`: implements `LlmApi`
- `ModelProvider`: outbound port, one per vendor
- `ModelRoute`: model, effort, output limit

## Rules

- One route for all roles today.

## Dependencies

- Uses: `asf-llm-gateway-api`
- Used by: `asf-llm-gateway-adapter-anthropic`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
