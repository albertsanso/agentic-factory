# asf-llm-gateway-client

HTTP implementation of `LlmApi`, used by the agent worker.

## Contents

- `HttpLlmClient`

## Rules

- Transport only. 503 and an unreachable gateway become a retryable `LlmException`, 402 one that says the budget is used up.
- Asks for `text/event-stream, application/json` and reads either by content type. A `problem` event means what its status means; a stream that ends without a final event is a failure to try again.
- Two limits: the read timeout of its `RestClient` covers the whole call (the worker sets `asf.worker.model-timeout`), and the idle limit of the constructor (`asf.worker.model-idle-timeout`) closes a stream that is silent for that long. The idle limit does not apply before the stream has started: a silent gateway may be an older one, so a gateway that freezes before the first heartbeat is noticed only by the limit of the whole call.
- An interrupt of the calling thread closes the connection, which the gateway takes as the end of the call.

## Dependencies

- Uses: `asf-llm-gateway-api`
- Used by: `asf-agent-worker-runtime`

## Tests

`./mvnw test -pl asf-llm-gateway/asf-llm-gateway-client -am` (`HttpLlmClientTest`, against a local server; `CompletionControllerTest` of the rest-api covers the pair).
