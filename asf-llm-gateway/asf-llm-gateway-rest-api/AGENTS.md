# asf-llm-gateway-rest-api

HTTP endpoint of the gateway.

## Contents

- `CompletionController`: `POST /completions`
- `EventStream`: the heartbeats of a long call; `HeartbeatInterval`: their validated interval
- `Contract`: translates between `api` and the domain

## Rules

- Reaches the domain only by pushing commands and queries; translates its answers to the types in `api`.
- A used up budget answers 402 with the reason, a retryable failure 503, any other 502. Keep `asf-llm-gateway-client` in step.
- A caller that accepts `text/event-stream` gets one if the call is not over after `HeartbeatInterval`: status 200, `Cache-Control: no-store`, `X-Accel-Buffering: no`, a `: heartbeat` comment line per interval, then one event, `completion` with the JSON of `Completion` or `problem` with a `ProblemDetail` that holds the status the call would have had. So a failure can come as an event of a 200 response. A call that ends sooner, and every call of a caller without `text/event-stream`, is answered with its own status and JSON.
- The call stays on the thread of the request (it keeps the span); a second thread writes the heartbeats. One lock covers every write and whether the call is over. A heartbeat that cannot be written interrupts the call, only while it runs, and the flag is cleared before the request ends.

## Dependencies

- Uses: `asf-llm-gateway-api`, `asf-llm-gateway-core`, `commons-core`
- Used by: `asf-llm-gateway-runtime`

## Tests

`./mvnw test -pl asf-llm-gateway/asf-llm-gateway-rest-api -am` (`CompletionControllerTest`: statuses and streams, what the client makes of them, and that a closed connection interrupts the call).
