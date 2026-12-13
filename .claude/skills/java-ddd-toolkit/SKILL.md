---
name: java-ddd-toolkit
description: Domain-driven design practices for Java/Maven projects built on the org.albertsanso libraries (commons-core and the in-memory command, query and event buses), plus a check that those dependencies are installed. Use this whenever you add or change an aggregate, entity, value object, domain event, repository, domain service, command, query, handler, event subscriber, JPA persistence adapter, REST controller or other adapter, published api interface or bus wiring in Java, when you lay out a new domain, api, adapter or persistence module, when you review how modules depend on the domain, when a bus push fails or an event never arrives, or when asked whether the albertsanso dependencies are set up, even if the user never says "DDD".
---

# Java DDD toolkit

How to build domain, application and persistence code on `org.albertsanso` `commons-core` and its in-memory buses. The patterns come from `tt-league-services`; the library behaviour below was tested against version `0.0.1-SNAPSHOT`.

The project you are in has the last word. Read its `AGENTS.md` / `CLAUDE.md` and look at a neighbouring class first: where its layout, names or error handling differ from this skill, follow the project and mention the difference if it matters. The exception is the access rule in section 3: existing code that breaks it is not a precedent.

## 1. Check the dependencies

Run this before writing code that imports `org.albertsanso`, and whenever the build cannot resolve it:

```bash
python3 <this skill's directory>/scripts/check_dependencies.py <project directory>
```

It only reads. It reports which artifacts are in the local Maven repository, which modules depend on them, and whether the project's Spring version ignores `javax.inject` annotations in the installed libraries or in the project.

- **MISSING**: the artifacts are built from source (`https://github.com/albertsanso/commons.git`) with `mvn install`. That writes to `~/.m2`, and cloning downloads code, so show the user the command and ask before running either.
- **No module depends on it**: add it to the module that needs it (see [references/wiring.md](references/wiring.md)).

## 2. Read the reference for the layer you are changing

| Changing | Read |
| --- | --- |
| Aggregate, value object, domain event, repository interface, domain service | [references/domain.md](references/domain.md) |
| Command, query, handler, subscriber, read model, REST controller, implementation of an api interface or other entry point | [references/application.md](references/application.md) |
| JPA entity, mapper, repository implementation, persistence test | [references/persistence.md](references/persistence.md) |
| Maven dependencies, bus beans, Spring configuration, a `push` that fails | [references/wiring.md](references/wiring.md) |

## 3. Keep the layers apart

```text
domain + application   commons-core only; no Spring, no JPA, no HTTP
persistence adapter    implements the domain's repository interfaces
published api          contract for other contexts: interfaces, DTOs, events; no logic, no domain types
inbound adapters       REST, MCP, CLI, jobs, workflow steps, implementations of the published api:
                       talk to CommandBus and QueryBus only
runtime                wires the beans and the buses; holds no business logic
```

In a Maven multi-module project the domain + application layer is the `-core` module, the contract is `-api`, and inbound adapters are `-rest-api` and the like.

**Package rule: commands, queries and their handlers live in `application`, one subpackage per use case.** In the `-core` module (or the domain + application layer of a single module), every `*Command`, `*CommandHandler`, `*Query` and `*QueryHandler` goes in `<core base package>.application.<use case>`. The use case is the message name without its suffix, in lower case: `RenameClubCommand` and `RenameClubCommandHandler` are alone in `application.renameclub`, `FindClubByIdQuery` and `FindClubByIdQueryHandler` in `application.findclubbyid`. Never put two pairs in one subpackage, or a pair directly in `application` or the base package. Details: [references/application.md](references/application.md#packages).

**Package rule: the model lives in `domain.model`, events in `domain.event`, ports in `domain.port`.** In the `-core` module (or the domain layer of a single module), every aggregate, entity and value object, with the enums and sealed types that describe their state, goes in `<core base package>.domain.model`, and every domain event in `<core base package>.domain.event`. Every outbound port, an interface that the domain calls and an adapter implements (repositories, gateways to external systems), goes in `<core base package>.domain.port`. Domain services, exceptions and read models go in none of the three. Details: [references/domain.md](references/domain.md#layout).

**Package rule: persistence is grouped by entity.** In a persistence module, all classes that store one domain entity (JPA entities, mappers, Spring Data helpers, repository implementations) are in `<persistence base package>.<entity>`, named after the entity in lower case: `Run` gives `persistence.run`. Details: [references/persistence.md](references/persistence.md).

**Access rule: whatever drives the domain goes through the buses.** An inbound adapter pushes a command to change something and a query to read something. It never calls an application service, domain service, handler, aggregate or repository.

| Module | May use from its own `-core` |
| --- | --- |
| Inbound adapter | Commands, queries, and the read models and values they carry |
| Outbound adapter (persistence, container tool, model provider) | The port it implements and the domain types in that port's signatures. The domain calls it, so it uses no bus |
| `-api` | Nothing, and `-core` does not depend on its own `-api` either |
| `-client` | Nothing: it implements `-api` over HTTP |
| Runtime | Everything, only to wire it |

How an `-api` interface reaches the domain, and how to check the rule: [references/application.md](references/application.md#entry-points).

Dependencies point inwards. Design the domain behaviour first and map persistence to it; a schema need is not a reason to put annotations or setters on an aggregate.

## 4. Traps in the libraries

None of these show up at compile time.

| What you do | What happens |
| --- | --- |
| Push a command or query with no registered handler | `NullPointerException` |
| Push a subclass of a handled message | Same: dispatch is by exact class name |
| Declare a query result type that differs from the handler's | `ClassCastException` where the result is used |
| Register two handlers for one message | `IllegalStateException` at startup |
| Publish an event nobody subscribes to | Nothing, silently |
| Let a subscriber throw | The publisher gets the exception; later subscribers do not run |
| Record events on an aggregate and do not publish them | No subscriber ever runs |
| Annotate your own classes with `javax.inject` under Spring Boot 4 | They are not found |

## 5. Before you finish

- Each persistence class is in the package of the entity it stores.
- Each entity and value object is in `domain.model`, each domain event in `domain.event`, and each outbound port in `domain.port`.
- Each command or query and its handler are together, and alone as a pair, in `application.<use case>`.
- Each new command or query has exactly one handler, and the bus can find it: there is a test that pushes it through a real bus, or the application was started.
- No inbound adapter uses more of `-core` than commands, queries and read models, and `-core` implements no `-api` interface. Run the check in [references/application.md](references/application.md#check-the-access-rule).
- Each event a subscriber waits for is published by the handler, after the save.
- Domain and handler tests run without Spring; persistence behaviour is tested against a database.
- Run the module's tests with `-am` and report what they showed.
