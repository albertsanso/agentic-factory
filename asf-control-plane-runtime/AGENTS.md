# asf-control-plane-runtime

Spring Boot process, port 8080: all authoritative state and the orchestrator.

## Contents

- `ControlPlaneApplication`
- `ContextConfiguration`: wires the `core` services
- `OrchestratorConfiguration`: the workflow definition and event subscriptions
- `PlatformConfiguration`: clock, outbox relay, one Flyway history per schema

## Rules

- Wiring only, no logic.
- A new database schema must be added to the list in `PlatformConfiguration`.
- A new event handler needs a `Subscription` bean.

## Dependencies

- Uses: `asf-work-management-persistence`, `asf-work-management-rest-api`, `asf-agent-execution-persistence`, `asf-agent-execution-rest-api`, `asf-execution-client`, `asf-orchestrator-dbos`, `asf-agent-execution-client` (test)
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-control-plane-runtime -am` (`FirstSliceTest`: the test plays the agent worker over HTTP, with PostgreSQL in Testcontainers).
