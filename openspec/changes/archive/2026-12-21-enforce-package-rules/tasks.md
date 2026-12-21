# Tasks

The code is fixed before the rules that it breaks are added, so that the build is green after each group.

## 1. Module

- [x] 1.1 Add the module `asf-architecture-tests` with ArchUnit 1.5.1 in test scope, its version in the root POM, and the dependencies of design decision 2. Verify that a first test imports the Java 25 classes of one `-core` module and finds its handlers; if ArchUnit cannot read them, stop
- [x] 1.2 Find all modules through the POMs and import their `target/classes` with the role from the module name. Verify with a test that a module without compiled classes fails with its name, that the runtimes are read, and that `./mvnw clean test -pl asf-architecture-tests -am` passes from a clean checkout
- [x] 1.3 Write `AGENTS.md` for the module, add it to the module index of the root `AGENTS.md` and to the table "First slice" with its module count in `docs/requirements/project-structure-and-modules.md`. Verify that the links resolve and the count matches the POMs

## 2. Fixes

- [x] 2.1 Move the composition of `Provenance` to a domain service and give `FindProvenanceByCommitQuery` and its handler their own package (decision 5), with the wiring in `BusConfiguration` and the imports of `AuditController`. Verify that `FindProvenanceTest` passes with unchanged expectations
- [x] 2.2 Add `ArtifactDetails` and use it in `StoredArtifact`, the handlers and `ArtifactStoreAdapter` (decision 5). Verify that the tests of `asf-knowledge-core` and `ArtifactPersistenceTest` pass, and that no file of `asf-knowledge-adapter-api` imports `domain.model.Artifact`

## 3. Rules

Each task adds, for each of its rules, a class in the test sources that breaks it and a test that expects the violation (decision 4).

- [x] 3.1 Add the rules for places and names in `-core`: messages and handlers, one pair per package, entities, events, ports. Verify that they pass on the code and report the samples
- [x] 3.2 Add the rules for dependencies of `-core`: `domain`, root package, use cases, own `api`, other contexts. Verify in the same way
- [x] 3.3 Add the rules for inbound adapters and `-client`. Verify in the same way, with a sample for each of handler, port, event, aggregate and domain service
- [x] 3.4 Add the rules for JPA classes. Verify in the same way, and that the four `*Key` records pass
- [x] 3.5 Give each rule a reason that names the section of `AGENTS.md` it comes from, and verify that it appears in the message of a sample violation
- [x] 3.6 Update the documentation: "There is no linter. The one static check ..." and the build commands in the root `AGENTS.md`; the planned `asf-platform-test` in `asf-platform/AGENTS.md`; the module list, the package `usecase` and the table of enforcement levels in `docs/requirements/project-structure-and-modules.md`. Verify with `grep -rn "asf-platform-test" --include=AGENTS.md --include=*.md . --exclude-dir=openspec` that no plan for that module is left

## 4. Integration

- [x] 4.1 Run `./mvnw clean verify -DskipITs` and verify that it passes and that the reports show the architecture tests
- [x] 4.2 Check in the CI run of the pull request that the job `modules` ran the architecture tests, and note how long they took. Done in run 50834529152: the module's 63 tests ran and passed; its step took 6.3 s of the 7 minutes of `modules`
