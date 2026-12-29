# asf-llm-gateway-runtime

Spring Boot process, port 8081.

## Contents

- `LlmGatewayApplication`: creates the Anthropic client and wires the gateway
- `SecurityConfiguration`: who may call it: only the agent worker, `POST /completions`
- `ModelPriceFiles`: reads the price list

## Rules

- `TracedModelProvider` adds the span of each call to Claude: model, tokens and cost, never prompt or answer.
- Health is on `ASF_MANAGEMENT_PORT` (9081) without a token; ready with credentials (`Credentials`, which calls one internal method of the SDK) and a control plane that answers.
- It signs its calls with the private key in `ASF_SERVICE_KEY_FILE` (`.asf/keys/llm-gateway.key`) and checks its callers with the public keys in `ASF_SERVICE_PUBLIC_KEYS_DIR` (`.asf/public-keys`, at least `agent-worker.pub`). Without them it does not start.
- A new endpoint needs a rule in `SecurityConfiguration` and in the table of `SecurityConfigurationTest`.
- Credentials come from the environment or an `ant auth login` profile. No other process may have them.
- `ASF_LLM_COMPACT_AT_TOKENS` (`asf.llm.compact-at-tokens`, 150,000) is the size at which conversations are summarised (`COMPACTED`, or `NOT_COMPACTED` if no summary came); 0 turns it off, and other values below 50,000 stop the start (`CompactionThreshold`). Conversations are always sent in full.
- `ASF_LLM_HEARTBEAT_INTERVAL` (`asf.llm.heartbeat-interval`, 10s) is how often a long call sends its worker something; zero or less, or more than 15s, stops the start. A call that takes longer is answered as an event stream, so a failure can come as a `problem` event (see the rest-api module).
- Model and effort are those of the run's agent version, which the answer of the budget check names; `ASF_LLM_MAX_OUTPUT_TOKENS` sets the output limit.
- `ASF_MODEL_PRICES_FILE` (`config/model-prices.yaml`) holds the prices; a call of a model without one has usage without a cost. The control plane reads the names in this file and publishes no agent version with another model, so change the form of the file together with `PricedModelsFile`.
- Secrets are always redacted from what goes to Claude (`Redactor` of the core). `ASF_LLM_REDACT_PERSONAL_DATA`, a comma-separated list of `email`, `iban` and `payment-card`, adds personal data; it is empty by default, and an unknown kind stops the start with a message that names it.
- Budgets are checked at `ASF_CONTROL_PLANE_URL` with a timeout of 5 seconds, up to three times if the connection fails or nobody is there (`RepeatedCall`, in the client).
- Usage is reported there too. Stopping tries for 5 seconds to deliver what waits.

## Dependencies

- Uses: `asf-llm-gateway-rest-api`, `asf-llm-gateway-adapter-anthropic`, `asf-agent-execution-client`, `asf-governance-client`, `asf-platform-web`
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-llm-gateway/asf-llm-gateway-runtime -am` (`ModelPricesTest`: the gateway starts with the price list of the repository, which prices the models of the shipped agents; `SecurityConfigurationTest`: who may call it; `IdentityTest`: no start without its key; `RedactionConfigurationTest`: personal data is off by default, an unknown kind stops the start; `CompactionConfigurationTest`: the size at which conversations are summarised; `HeartbeatConfigurationTest`: the heartbeat interval; `BudgetCheckRepeatTest`: a budget check while a control plane is lost; `TracesTest`: the spans, also of a slow call).
