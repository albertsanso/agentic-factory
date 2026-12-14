# asf-control-plane-runtime

Spring Boot process, port 8080: all authoritative state and the orchestrator.

## Contents

- `ControlPlaneApplication`
- `BusConfiguration`: registers every command and query handler
- `ContextConfiguration`: the `api` implementations that contexts use
- `OrchestratorConfiguration`: the delivery workflow and event subscriptions
- `WorkflowConfiguration`, `WorkflowFiles`: read `config/workflows` and the role names of `config/agents`, and publish new versions
- `PlatformConfiguration`: clock, outbox relay, failed events and cleanup with their schedules, JPA scanning, one Flyway history per schema

## Rules

- Wiring only, no logic.
- A handler that is missing in `BusConfiguration` shows up as a `NullPointerException` when its message is pushed.
- A new database schema must be added to the list in `PlatformConfiguration`.
- Keep `spring.jpa.open-in-view` off: repositories rely on loading fresh state after they lock a row.
- A new event handler needs a `Subscription` bean.
- Handlers that use another context take its `api` interface with `@Lazy`, as its adapter needs the buses.
- Versions are published in a `SmartInitializingSingleton`, so before the web server, the outbox relay and DBOS start. With a wrong definition the process does not start.
- An attempt limit, retry delay, retention or cleanup interval under `asf.outbox` that is not above zero also stops the start.
- The cleanup runs at a fixed rate, so on a thread of its own: with a fixed delay it would hold up the relay.
- `ASF_WORK_ITEM_BUDGET_USD` and `ASF_RUN_BUDGET_USD` set the default budgets; with one that is not above zero the process does not start.

## Dependencies

- Uses: `asf-project-workflow-adapter-api`, `asf-project-workflow-persistence`, `asf-work-management-adapter-api`, `asf-agent-execution-adapter-api`, `asf-work-management-persistence`, `asf-work-management-rest-api`, `asf-agent-execution-persistence`, `asf-agent-execution-rest-api`, `asf-execution-client`, `asf-governance-persistence`, `asf-governance-rest-api`, `asf-orchestrator-dbos`, `asf-platform-messaging-rest-api`, `asf-agent-execution-client` (test), `asf-governance-client` (test)
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-control-plane-runtime -am` (`FirstSliceTest`: the test plays the agent worker over HTTP; `WorkflowFilesTest`; `WorkflowPublicationTest` and `OutboxSettingsTest`: starts that must fail; all with PostgreSQL in Testcontainers).
