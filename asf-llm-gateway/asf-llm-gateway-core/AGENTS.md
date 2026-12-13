# asf-llm-gateway-core

Chooses the model for a request.

## Contents

- Package `domain.model`: `Message`, `ModelAnswer`, `ModelRequest`, `ModelRoute`, `OfferedTool`, `RequestedTool`, `ToolReply` (entities and value objects)
- `CompleteConversationCommand` and its handler: the way in; the handler chooses the model; in the `application.<use case>` package
- `ModelRequest`, `ModelAnswer`, `Message`, `OfferedTool`, `RequestedTool`, `ToolReply`, `ModelFailure`: values it carries
- `ModelProvider`: outbound port, one per vendor; in package `domain.port`
- `ModelRoute`: model, effort, output limit

## Rules

- Does not depend on `asf-llm-gateway-api`; the REST adapter translates. Keep `Message` as opaque and append-only as `Turn` there.
- A new handler must be registered in `LlmGatewayApplication`.
- One route for all roles today.

## Dependencies

- Uses: `asf-platform-kernel`, `commons-core`
- Used by: `asf-llm-gateway-adapter-anthropic`, `asf-llm-gateway-rest-api`

## Tests

No tests of its own. Covered by `DeliveryIT` (`asf-e2e-tests`).
