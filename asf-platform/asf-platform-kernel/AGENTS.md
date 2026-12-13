# asf-platform-kernel

Types that several contexts need in their contracts.

## Contents

- `DomainEvent`: marker for events published by the project that owns the state
- `WorkItemId`, `RunId`: typed IDs

## Rules

- No dependencies and no frameworks. Every `api` module depends on this one only.
- Add a type here only when two contexts would otherwise depend on each other.

## Dependencies

- Uses: nothing in this project
- Used by: `asf-agent-execution-api`, `asf-execution-api`, `asf-llm-gateway-api`, `asf-platform-messaging`, `asf-project-workflow-api`, `asf-work-management-api`

## Tests

No tests of its own. Covered by the tests of the modules that use it.
