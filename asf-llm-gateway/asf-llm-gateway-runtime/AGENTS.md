# asf-llm-gateway-runtime

Spring Boot process, port 8081.

## Contents

- `LlmGatewayApplication`: creates the Anthropic client and wires the gateway
- `ModelPriceFiles`: reads the price list

## Rules

- Credentials come from the environment or an `ant auth login` profile. No other process may have them.
- `ASF_LLM_MODEL` and `ASF_LLM_EFFORT` set the route; `ASF_LLM_MAX_OUTPUT_TOKENS` sets the output limit.
- `ASF_MODEL_PRICES_FILE` (`config/model-prices.yaml`) holds the prices; without one for `ASF_LLM_MODEL` the process does not start.
- Budgets are checked at `ASF_CONTROL_PLANE_URL` with a timeout of 5 seconds.
- Usage is reported there too. Stopping tries for 5 seconds to deliver what waits.

## Dependencies

- Uses: `asf-llm-gateway-rest-api`, `asf-llm-gateway-adapter-anthropic`, `asf-agent-execution-client`, `asf-governance-client`
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-llm-gateway/asf-llm-gateway-runtime -am` (`ModelPricesTest`: the gateway starts with the price list of the repository).
