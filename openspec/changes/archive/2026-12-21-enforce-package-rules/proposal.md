# Proposal

## Why

Maven and the Enforcer keep modules apart, but nothing checks the package and access rules inside a context that `AGENTS.md` and the `java-ddd-toolkit` skill describe. The code follows almost all of them today, so this is the cheapest moment to turn them into tests: three places need a fix.

## What Changes

- Add one module, `asf-architecture-tests`, with ArchUnit rules over the classes of every module. It fails if a module is not covered, so that a new one cannot be forgotten.
- Check in every `-core`: where commands, queries, handlers, entities, events and ports live; that `domain` does not use `application`; that use cases do not use each other; that a context uses other contexts only through their `api`, and not its own.
- Check in inbound adapters: no handlers, ports, domain events, domain services or aggregates. Check in `-persistence`: names and places of JPA classes, and one package per entity.
- Fix the three places that break a rule: `application.findprovenance` holds two queries, one of whose handlers calls the other; `ArtifactStoreAdapter` receives the aggregate `Artifact` from the bus; and `AuditController` receives the aggregate `AuditEntry`.
- Drop the plan for `asf-platform-test` from the documentation.

Out of scope:

- **Shared test fixtures**, which this change planned before. 21 of the 23 test files that create a PostgreSQL container are in `asf-control-plane-runtime`, so a helper inside that module is enough and can be a change of its own. The Git repositories of the tests differ too much to share, and a shared module with Spring in it would break the Enforcer rule in every `core`.
- **`domain` using only `domain`.** Exceptions and read models stay in the root package of a `core` on purpose, and entities and ports use them.

## Capabilities

### New Capabilities

None. This change sets `skip_specs: true`.

### Modified Capabilities

None.

## Impact

- **Affected:** the build, `asf-governance-core`, `asf-knowledge-core`, `asf-knowledge-adapter-api`, the wiring in `asf-control-plane-runtime`, and documentation. No change in behaviour, HTTP contracts or the database.
- **New dependency:** ArchUnit, in test scope and in the new module only.
- **Roadmap phase:** 1
- **Depends on:** nothing
