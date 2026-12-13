# asf-work-management-core

Domain model and use cases of work items.

## Contents

- Package `domain.model`: `Intent`, `WorkItem`, `WorkItemStatus` (entities and value objects)
- `WorkItem`: aggregate root that owns the lifecycle
- `Intent`: entity, what a requester asked for; never changes
- `IntentReceivedEvent`: recorded by a new `WorkItem`; in package `domain.event`
- `SubmitIntentCommand`, `EnterStageCommand`, `CompleteWorkItemCommand`, `BlockWorkItemCommand`, `FindWorkItemQuery`, `FindRepositoriesQuery`: the way in, each with its handler; each pair in its own `application.<use case>` package
- `WorkItemDetails`, `WorkItemStatus`: what a query answers
- `IntentRejection`: why an intent was refused
- `WorkItemRepository`: outbound port, in package `domain.port`

## Rules

- Does not depend on `asf-work-management-api`; adapters translate.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).
- An intent is accepted only if `SandboxApi` names its repository; if that cannot be asked, it is refused.
- State changes go through `WorkItem` methods. A `DONE` item cannot change.
- `createNew` records events, `createExisting` (loading from storage) does not.
- The repository contract is transactional: `create` stores intent, work item and recorded events together; `update` locks the row.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-execution-api`, `commons-core`
- Used by: `asf-work-management-adapter-api`, `asf-work-management-persistence`, `asf-work-management-rest-api`

## Tests

`./mvnw test -pl asf-work-management/asf-work-management-core -am` (`WorkItemTest`, `SubmitIntentCommandHandlerTest`). The use cases are covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
