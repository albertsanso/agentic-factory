# asf-platform-kernel

Types that several contexts need in their contracts.

## Contents

- `DomainEvent`: marker for events published by the project that owns the state; not the `DomainEvent` of `commons-core`, which aggregates record
- `WorkItemId`, `RunId`: typed IDs

## Rules

- No dependencies and no frameworks. Every `api` module depends on this one only.
- Add a type here only when two contexts would otherwise depend on each other.

## Dependencies

- Uses: nothing in this project
- Used by: `asf-agent-execution-api`, `asf-agent-execution-core`, `asf-execution-api`, `asf-execution-core`, `asf-llm-gateway-api`, `asf-llm-gateway-core`, `asf-platform-messaging`, `asf-project-workflow-api`, `asf-work-management-api`, `asf-work-management-core`

## Tests

No tests of its own. Covered by the tests of the modules that use it.
