# asf-orchestrator-dbos

Durable workflows with DBOS, started by domain events.

## Contents

- `WorkflowStarter`: one workflow per event; the event ID is the workflow ID
- `DeliveryWorkflow`: performs one transition, then ends

## Rules

- Asks the interpreter through the query bus, and other contexts through their `api`.
- Never wait inside a workflow; the next event starts the next one.
- Side effects go inside steps, and steps can repeat: every call must be idempotent. The event ID is also the new run ID.
- When the steps of a workflow change, change `dbos.application.version` in `asf-control-plane-runtime`.

## Dependencies

- Uses: `asf-orchestrator-core`, `asf-work-management-api`, `asf-agent-execution-api`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
