# asf-llm-gateway-rest-api

HTTP endpoint of the gateway.

## Contents

- `CompletionController`: `POST /completions`
- `Contract`: translates between `api` and the domain

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- A used up budget answers 402 with the reason, a retryable failure 503, any other 502. Keep `asf-llm-gateway-client` in step.

## Dependencies

- Uses: `asf-llm-gateway-api`, `asf-llm-gateway-core`, `commons-core`
- Used by: `asf-llm-gateway-runtime`

## Tests

`./mvnw test -pl asf-llm-gateway/asf-llm-gateway-rest-api -am` (`CompletionControllerTest`: what the client makes of 402 and 503).
