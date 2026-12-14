# asf-llm-gateway-core

Chooses the model for a request, holds runs to their budgets, prices usage and reports it.

## Contents

- Package `domain.model`: `Message`, `ModelAnswer`, `ModelPrice`, `ModelRequest`, `ModelRoute`, `OfferedTool`, `PriceList`, `RequestedTool`, `TokenUsage`, `ToolReply` (entities and value objects)
- `CompleteConversationCommand` and its handler: the way in; the handler asks `RunAllowance` first, chooses the model and records the usage of answers, also of those that broke off; in the `application.<use case>` package
- `ModelRequest`, `ModelAnswer`, `Message`, `OfferedTool`, `RequestedTool`, `ToolReply`, `TokenUsage`, `ModelFailure`: values it carries
- `RunAllowance`: asks `BudgetGuard` before each call and remembers what is left, for when it cannot ask; `BudgetUsedUp` when nothing is
- `PriceList`: cost of a `TokenUsage`, not rounded
- `UsageRecorder`: logs and prices each call and reports it from its own thread until the ledger takes it
- `ModelProvider`: outbound port, one per vendor; in package `domain.port`
- `ModelRoute`: model, effort, output limit

## Rules

- Does not depend on `asf-llm-gateway-api`; the REST adapter translates. Keep `Message` as opaque and append-only as `Turn` there.
- A new handler must be registered in `LlmGatewayApplication`.
- One route for all roles today.
- Only the control plane declares a budget used up. While usage of a run waits or the control plane cannot be reached, a call goes on only within the remembered rest, and otherwise fails as one to try again.
- Recording usage never holds up or fails an answer. Calls wait in memory; a retry repeats the call ID.
- A log line has tokens and cost, never content.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-agent-execution-api`, `asf-governance-api`, `commons-core`
- Used by: `asf-llm-gateway-adapter-anthropic`, `asf-llm-gateway-rest-api`, `asf-llm-gateway-runtime`

## Tests

`./mvnw test -pl asf-llm-gateway/asf-llm-gateway-core -am` (`PriceListTest`, `UsageRecorderTest`, `RunAllowanceTest`, `CompleteConversationCommandHandlerTest`).
