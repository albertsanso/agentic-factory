# asf-orchestrator-dbos

Durable workflows with DBOS, started by domain events.

## Contents

- `WorkflowStarter`: one workflow per event; the event ID is the workflow ID
- `DeliveryWorkflow`: performs one transition (after reading the workflow of the work item in a step, and for defects also the rework rounds), or cancels the runs of a cancelled work item, then ends

## Rules

- Asks the interpreter through the query bus, and other contexts through their `api`.
- Never wait inside a workflow; the next event starts the next one.
- Side effects go inside steps, and steps can repeat: every call must be idempotent. The event ID is also the new run ID, except for `StageRequested`, which names it.
- Read what a decision depends on in a step before the transition that changes it, so that a repeated workflow decides the same.
- Request a run only if `enterStage` or `rework` allows it, and read the work item again afterwards: a cancel in between must still stop the run.
- When the steps of a workflow change, change `dbos.application.version` in `asf-control-plane-runtime`.

## Dependencies

- Uses: `asf-orchestrator-core`, `asf-project-workflow-api`, `asf-work-management-api`, `asf-agent-execution-api`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-orchestrator/asf-orchestrator-dbos -am` (`DeliveryWorkflowTest`, with a mocked `DBOS` that runs each step at once; `WorkflowSerializationTest`). Also covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
