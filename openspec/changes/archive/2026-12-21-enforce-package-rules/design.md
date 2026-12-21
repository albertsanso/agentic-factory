# Design

## Context

See proposal.md - Why. An import-based scan of the 722 main classes gave this picture; it does not see references within a package or by full name, which ArchUnit does see.

| Rule | Today |
| --- | --- |
| A `core` uses neither its own `api` nor the internals of another context | holds |
| `domain` does not use `application`; use cases do not use each other | holds |
| Places of events, ports and entities; persistence grouped by entity | holds |
| Inbound adapters use no handlers, ports or domain services | holds |
| One message and its handler per use case package | `findprovenance` holds two pairs |
| Inbound adapters use no aggregates | `ArtifactStoreAdapter` uses `Artifact`; `AuditController` uses `AuditEntry`, which the scan did not see because it is never imported |
| `@Entity` classes are named `*JPA` | holds; four `@Embeddable` records are named `*Key` |

Constraints:

- **Roles are in module names, not in package names.** Inbound adapters are in `rest`, `adapter.api`, `mcp` and `dbos`, outbound ones in `github` or `adapter.docker`.
- **The jars of the runtimes hide their classes.** Spring Boot repackages them under `BOOT-INF/classes`, where a class path scan does not find them.
- **The Enforcer rule covers test scope.** What a `core` module has on its test class path must be free of frameworks.

## Goals / Non-Goals

**Goals:**

- One place that states the rules and their exceptions.
- Coverage that does not depend on somebody remembering a new module.
- Messages that name the rule and where it is described.

**Non-Goals:**

- Rules about style, naming in general or cycles between packages. The root package of a `core` and its `domain` use each other by design.
- Rules for runtimes. They may use everything, to wire it.
- Replacing the Enforcer rule, which also sees transitive dependencies.

## Decisions

### 1. One module that tests all others

```
 pom.xml --(modules, read recursively)--> every module with src/main/java
                                                 |
                       <module>/target/classes --+--> classes, with the role from the
                                                      module name (-core, -rest-api, ...)
                                                             |
                                                             v
                                                      rules of that role
```

`asf-architecture-tests` is a top-level module next to `asf-e2e-tests`. Its tests are unit tests (`*Test`), so they run in `./mvnw test` and in the job `modules` of CI without a change to `build.yml`.

*Alternative:* a test class in each module, with the rules in a shared `asf-platform-test`. It would also run with `-pl <module> -am`. Rejected: about 60 POMs and classes to add, a new module without one passes silently, and exceptions are spread out.

### 2. Classes come from `target/classes`, found through the POMs

The test starts at the root POM, follows `<modules>` and imports `target/classes` of each module that has `src/main/java`. A module without compiled classes fails the test with its name. So the module list is the one that Maven builds, and runtimes are read like all others.

The POM of the new module depends in test scope on the five runtimes and on whatever modules they do not reach. As in `asf-e2e-tests`, this orders the build, and it makes `-pl asf-architecture-tests -am` build everything the test reads.

*Alternative:* scan the class path. Rejected: it misses the runtimes, and a missing dependency goes unnoticed.

### 3. The rules

`<core>` is the base package `dev.asf.<context>.core`.

| Applies to | Rule |
| --- | --- |
| `-core` | `*Command`, `*Query` and their handlers are in `<core>.application.<use case>`, named after the message; each such package holds exactly one message and its handler |
| `-core` | Subclasses of `Entity` are in `domain.model`, domain events in `domain.event` |
| `-core` | `domain.port` holds only interfaces, and a top-level interface elsewhere is sealed: any other is a port in the wrong place |
| `-core` | `domain` does not use `application`; the root package does not either; use cases do not use each other |
| `-core` | Of other contexts only `api` is used, and the own `api` is not |
| `-rest-api`, `-adapter-api`, `-mcp-server`, `-dbos` | From the own `core`: no handlers, no `domain.port`, no `domain.event`, no subclass of `Entity`, and no domain service |
| `-client` | Nothing from any `core` |
| `-persistence` | `@Entity` classes are named `*JPA`; no class is directly in the base package |
| All others | No class with `@Entity` |

A **domain service** is recognised as a class in the root package of a `core` that is not a record, enum, interface or exception. This matches what adapters use today: only read models, rejections and exceptions.

`@Embeddable` keys are exempt from the name `*JPA`: they are package-private records that only their entity uses.

Rules are allowed no list of tolerated violations: all known ones are fixed first. ArchUnit fails a rule that matches no class, and this setting stays on.

### 4. Every rule is shown to fail

A rule with a wrong package pattern passes for the wrong reason. The test sources of the module therefore hold small classes that break each rule, and a test expects each rule to report them. They are not under a module's `target/classes`, so the real check does not see them.

### 5. The three fixes

**Provenance.** The composition of a `Provenance` moves from `FindProvenanceQueryHandler` to a domain service in `dev.asf.governance.core`. Both handlers use it, and `FindProvenanceByCommitQuery` moves with its handler to `application.findprovenancebycommit`.

*Alternative:* one query with either a work item or a commit. Rejected: two questions in one message, with one field always empty.

**Artifacts.** `asf-knowledge-core` gets a read model `ArtifactDetails` with the fields of the aggregate. `StoredArtifact` holds it in place of the `Artifact`, and `StoreArtifactCommandHandler` and `FindArtifactVersionsQueryHandler` answer with it. The handlers convert; `ArtifactRepository` keeps the aggregate. The published `api` does not change.

*Alternative:* exempt `Artifact`, which never changes after it is stored. Rejected: it still exposes the events and methods of an aggregate, and the first exception invites the next.

**Audit entries.** Found by the rule itself. `asf-governance-core` gets a read model `AuditEntryDetails`, which `FindAuditEntriesQueryHandler` answers with; `AuditEntryRepository` keeps the aggregate. The HTTP answer does not change.

## Risks / Trade-offs

- [ArchUnit may not read Java 25 class files] → Task 1.1 checks this before anything else. If 1.5.1 cannot, stop and reconsider.
- [Building a single module does not run the rules] → CI does, on every pull request, and `AGENTS.md` names the command.
- [Without `clean`, `target/classes` can hold a class whose source was deleted] → CI builds from a fresh checkout; the failure names the class.
- [ArchUnit finds violations that the scan missed] → Fix small ones in this change. If a rule turns out to contradict the code widely, change the rule here with the owner first.
- [Casting a bus response to an aggregate without using it is not detected] → Accepted: any use of the object is.
