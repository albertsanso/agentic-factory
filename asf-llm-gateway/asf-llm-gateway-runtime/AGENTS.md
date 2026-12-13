# asf-llm-gateway-runtime

Spring Boot process, port 8081.

## Contents

- `LlmGatewayApplication`: creates the Anthropic client and wires the gateway

## Rules

- Credentials come from the environment or an `ant auth login` profile. No other process may have them.
- `ASF_LLM_MODEL` and `ASF_LLM_EFFORT` set the route; the output limit is fixed in `application.yaml`.

## Dependencies

- Uses: `asf-llm-gateway-rest-api`, `asf-llm-gateway-adapter-anthropic`
- Used by: `asf-e2e-tests` (test)

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
