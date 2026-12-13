# asf-work-management-core

Domain model and use cases of work items.

## Contents

- `WorkItem`: aggregate root that owns the lifecycle
- `Intent`: what a requester asked for
- `WorkItemService`: implements `WorkItemApi`; `submitIntent`
- `WorkItemRepository`: outbound port

## Rules

- State changes go through `WorkItem` methods. A `DONE` item cannot change.
- The repository contract is transactional: `create` stores intent, work item and event together; `update` locks the row.

## Dependencies

- Uses: `asf-work-management-api`
- Used by: `asf-work-management-persistence`, `asf-work-management-rest-api`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
