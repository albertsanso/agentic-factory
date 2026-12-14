# asf-llm-gateway-core

Chooses the model for a request, prices its usage and reports it.

## Contents

- Package `domain.model`: `Message`, `ModelAnswer`, `ModelPrice`, `ModelRequest`, `ModelRoute`, `OfferedTool`, `PriceList`, `RequestedTool`, `TokenUsage`, `ToolReply` (entities and value objects)
- `CompleteConversationCommand` and its handler: the way in; the handler chooses the model and records the usage of answers, also of those that broke off; in the `application.<use case>` package
- `ModelRequest`, `ModelAnswer`, `Message`, `OfferedTool`, `RequestedTool`, `ToolReply`, `TokenUsage`, `ModelFailure`: values it carries
- `PriceList`: cost of a `TokenUsage`, not rounded
- `UsageRecorder`: logs and prices each call and reports it from its own thread until the ledger takes it
- `ModelProvider`: outbound port, one per vendor; in package `domain.port`
- `ModelRoute`: model, effort, output limit

## Rules

- Does not depend on `asf-llm-gateway-api`; the REST adapter translates. Keep `Message` as opaque and append-only as `Turn` there.
- A new handler must be registered in `LlmGatewayApplication`.
- One route for all roles today.
- Recording usage never holds up or fails an answer. Calls wait in memory; a retry repeats the call ID.
- A log line has tokens and cost, never content.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-agent-execution-api`, `commons-core`
- Used by: `asf-llm-gateway-adapter-anthropic`, `asf-llm-gateway-rest-api`, `asf-llm-gateway-runtime`

## Tests

`./mvnw test -pl asf-llm-gateway/asf-llm-gateway-core -am` (`PriceListTest`, `UsageRecorderTest`, `CompleteConversationCommandHandlerTest`).
