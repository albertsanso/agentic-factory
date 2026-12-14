# asf-control-plane-runtime

Spring Boot process, port 8080: all authoritative state and the orchestrator.

## Contents

- `ControlPlaneApplication`
- `BusConfiguration`: registers every command and query handler
- `ContextConfiguration`: the `api` implementations that contexts use
- `OrchestratorConfiguration`: the workflow definition and event subscriptions
- `PlatformConfiguration`: clock, outbox relay, JPA scanning, one Flyway history per schema

## Rules

- Wiring only, no logic.
- A handler that is missing in `BusConfiguration` shows up as a `NullPointerException` when its message is pushed.
- A new database schema must be added to the list in `PlatformConfiguration`.
- Keep `spring.jpa.open-in-view` off: repositories rely on loading fresh state after they lock a row.
- A new event handler needs a `Subscription` bean.
- Handlers that use another context take its `api` interface with `@Lazy`, as its adapter needs the buses.
- `ASF_WORK_ITEM_BUDGET_USD` and `ASF_RUN_BUDGET_USD` set the default budgets; with one that is not above zero the process does not start.

## Dependencies

- Uses: `asf-work-management-adapter-api`, `asf-agent-execution-adapter-api`, `asf-work-management-persistence`, `asf-work-management-rest-api`, `asf-agent-execution-persistence`, `asf-agent-execution-rest-api`, `asf-execution-client`, `asf-governance-persistence`, `asf-governance-rest-api`, `asf-orchestrator-dbos`, `asf-agent-execution-client` (test), `asf-governance-client` (test)
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-control-plane-runtime -am` (`FirstSliceTest`: the test plays the agent worker over HTTP, with PostgreSQL in Testcontainers).
