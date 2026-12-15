# asf-work-management-core

Domain model and use cases of work items.

## Contents

- Package `domain.model`: `Intent`, `WorkItem`, `WorkItemStatus`, `Clarification` (entities and value objects)
- `WorkItem`: aggregate root that owns the lifecycle
- `Intent`: entity, what a requester asked for; never changes
- `IntentReceivedEvent`, `StageRequestedEvent`, `DeliveryRequestedEvent`, `WorkItemCancelledEvent`: recorded by `WorkItem`; in package `domain.event`
- `SubmitIntentCommand`, `EnterStageCommand`, `ReworkCommand`, `AwaitApprovalCommand`, `AwaitDeliveryCommand`, `RequestChangesCommand`, `CompleteWorkItemCommand`, `BlockWorkItemCommand` (the orchestrator), `RetryWorkItemCommand`, `AnswerWorkItemCommand`, `CancelWorkItemCommand`, `PauseWorkItemCommand`, `ResumeWorkItemCommand` (a person), `FindWorkItemQuery`, `FindRepositoriesQuery`: the way in, each with its handler; each pair in its own `application.<use case>` package
- `WorkItemDetails`, `WorkItemStatus`: what a query answers
- `IntentRejection`: why an intent was refused
- `WorkItemActions`: carries out an action of a person and turns `ActionNotAllowedException` into a `WorkItemRejection`
- `WorkItemRepository`: outbound port, in package `domain.port`

## Rules

- Does not depend on `asf-work-management-api`; adapters translate.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).
- An intent is accepted only if `SandboxApi` names its repository; if that cannot be asked, it is refused.
- A work item follows the workflow version that was current when its intent was accepted, and keeps it.
- State changes go through `WorkItem` methods. A `DONE` or `CANCELLED` item cannot change.
- `runId` is the run the item waits for. An outcome of another run is ignored without an error, or DBOS would repeat the step. Every action that requests a stage gives it a new one. Items from before it was stored have none and accept any.
- `rework` counts a round only when the work item takes on the new run, so a repeated or late call counts nothing. A retry, an answer and requested changes set the count to 0.
- `AWAITING_APPROVAL` can be paused and cancelled, not answered or retried. `awaitingApproval` is kept during a pause, so that `resume` returns to waiting.
- `DELIVERING` (`delivering` is the flag) waits for change delivery, like a run: `awaitDelivery` is accepted only for the run that is awaited. It can be cancelled and, once delivery failed, retried (which delivers again); it cannot be paused or answered. `complete` ends it, `block` blocks it.
- A requested change is a `Clarification` of kind `REQUESTED_CHANGE`, so every later run receives it in order with the answers.
- A person's action that the status does not allow throws `ActionNotAllowedException`, so the update rolls back. It must not extend `IllegalStateException` or `IllegalArgumentException`, which Spring translates on the way out of the repository.
- `createNew` records events, `createExisting` (loading from storage) does not.
- The repository contract is transactional: `create` stores intent, work item and recorded events together; `update` locks the row.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-execution-api`, `asf-project-workflow-api`, `commons-core`
- Used by: `asf-work-management-adapter-api`, `asf-work-management-persistence`, `asf-work-management-rest-api`

## Tests

`./mvnw test -pl asf-work-management/asf-work-management-core -am` (`WorkItemTest`, `SubmitIntentCommandHandlerTest`). The use cases are covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
