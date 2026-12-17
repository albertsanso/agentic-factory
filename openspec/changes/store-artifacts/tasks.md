# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. All five processes change their contracts together (see design.md - Migration Plan, release 1).

## 1. The knowledge context

- [ ] 1.1 Create `asf-knowledge` with `asf-knowledge-api` (artifact records, `ArtifactStore`), `asf-knowledge-core` (package `artifact`), `asf-knowledge-persistence` and `asf-knowledge-adapter-api`; add them to the parent `pom.xml` and the Enforcer rule, write `asf-knowledge/AGENTS.md` and one per submodule, add the context to the module table of the root `AGENTS.md`; and verify with `./mvnw verify -pl asf-knowledge/asf-knowledge-core -am` that the Enforcer rule passes
- [ ] 1.2 Add the `Artifact` aggregate (work item, stage, type, version, run, attempt, schema version, SHA-256, size), the `ArtifactContent` port, `StoreArtifactCommand` with its handler (next version per work item, stage and type; the same content stored once) and the queries for the latest and for all versions; and verify with handler tests that a second round stores version 2 and keeps version 1, that storing the same command twice stores one artifact, and that equal content from two artifacts is stored once
- [ ] 1.3 Add the `knowledge` schema with its first Flyway migration (`artifact`, `artifact_content`, `artifact_type`), the JPA entities and repository in `persistence.artifact`, the PostgreSQL `ArtifactContent` adapter, an `ArtifactStored` event appended to the outbox in the same transaction, and the schema in the list of `PlatformConfiguration` after `agent_execution`; and verify with a persistence test that the artifact, its content and its event are written together or not at all
- [ ] 1.4 Wire the handlers in the control plane (`BusConfiguration`, `ContextConfiguration`) and the in-process `ArtifactStore`; update `asf-control-plane-runtime/AGENTS.md`; and verify that `FirstSliceTest` still passes

## 2. Artifact types

- [ ] 2.1 Add `PublishArtifactTypesCommand` with its handler, and a reader of `config/artifact-types/<type>/<version>.json` in the control plane like `AgentFiles`, published at startup before the agents: immutable, highest version wins, a changed published version stops the start; and verify in an `ArtifactTypePublicationTest` like `AgentPublicationTest` that the shipped types publish, an invalid schema stops the start naming the file, and a changed published version stops the start
- [ ] 2.2 Ship the types `report@1.0.0` (today's report: Markdown text and whether defects were found), `change-set@1.0.0` and `legacy-report` (no schema) in `config/artifact-types`; and verify that the control plane starts with them
- [ ] 2.3 Add `produces: {type, version}` to `agent.yaml`, refuse to publish an agent version that names an unpublished type or version, treat a published version without `produces` (such as `coder@1.0.0`, which work items may be pinned to) as producing `report@1.0.0`, the shape it already answers in; set it on the shipped `coder` and `tester` as a new agent version of each; update `asf-agent-execution/AGENTS.md`; and verify with a handler test and in `AgentPublicationTest` that an unknown type stops the start and the shipped versions publish

## 3. Reports are validated

- [ ] 3.1 Send the schema of the produced type with the claim of a run (`ClaimedRun`), use it in `Agent` as the shape of the report in place of the fixed `output` field, and count a report that breaks it as an unusable answer against `MAX_UNUSABLE_ANSWERS`; update the `AGENTS.md` of the worker modules; and verify with worker tests that an invalid report is answered with a request to repair it, and that a third one fails the run
- [ ] 3.2 Validate the report again in the control plane when a run finishes, and fail the run with a reason that names the type and the schema error when it is invalid; and verify with a `FinishRunCommandHandler` test that an invalid report fails the run and stores no artifact, and in an orchestrator test that the work item is blocked with that reason (spec: Artifacts follow a schema, Invalid report)

## 4. Outputs are stored as artifacts

- [ ] 4.1 Store the report and the collected change set of each finished run as artifacts, and each imported change of a pull request's branch as a change set produced by delivery, while still writing `run.output`, `run.patch` and `imported_change.patch`; and verify with handler tests that a finished run, a run with defects and an imported change each store their artifacts (spec: Outputs are stored as artifacts, Second round)
- [ ] 4.2 Make `StageResults`, `FindChangesQueryHandler` and the patch download (`ChangesController`) read only artifacts, keeping the fields and order of their answers; update the `AGENTS.md` of `asf-agent-execution`; and verify that the existing tests of governance (`Evidence`, `RiskAssessor`, `OpenGateCommandHandler`) and change delivery (`PullRequestDescription`, `DeliverChangeCommandHandler`, `CheckPullRequestCommandHandler`) pass unchanged

## 5. Change sets by reference

- [ ] 5.1 Replace the patch in `RunGrant` and `TokenGrant` with `{baseCommit, sha256, threeWay}`, and stop loading the patch in `FindTokenGrantQueryHandler`; and verify with a handler test that a grant holds no change content (spec: The content of a change set is fetched once per attempt, Later tool calls)
- [ ] 5.2 Add the control-plane endpoint that returns the starting change set of the attempt its run token belongs to, with a rule in `SecurityConfiguration` for the tool gateway only, and the method in `RunAccess` and its client; and verify with controller tests that the tool gateway gets its attempt's content, that another attempt's change set cannot be asked for, and that other callers are refused (spec: Other attempt)
- [ ] 5.3 Make the tool gateway's `Workspace` fetch the content once, when it opens the sandbox; update the `AGENTS.md` of the tool-gateway modules; and verify in `ToolGatewayTest` and the MCP endpoint test that the first call creates the sandbox with the change and later calls fetch no content

## 6. Existing data

- [ ] 6.1 Add the one-time migration in `knowledge` that copies `run.output` into `legacy-report` artifacts and `run.patch` and `imported_change.patch` into change sets, as version 1, hashed with `sha256()`, skipping rows that already have an artifact; ship the same SQL as a script; and verify with a migration test like `AgentPinMigrationTest`, on a database holding runs and imported changes from before, that `StageResults` answers the same as before the upgrade and that running the script again adds nothing
- [ ] 6.2 Describe in the README the artifact types and their folder, the `produces` key of `agent.yaml`, the upgrade that deploys all five processes together, and the script to run after an upgrade that follows a rollback; and verify that the documented example type parses with the control plane's reader

## 7. End to end

- [ ] 7.1 Adapt `Factory` to `config/artifact-types`, and verify that `DeliveryIT` passes with the shipped types
- [ ] 7.2 Verify in `DeliveryIT` that when the Tester finds defects, the work item holds two versions of the Coder's report and change set, and that `FakeClaude` answering with a report that breaks its schema three times blocks the work item with the schema error
- [ ] 7.3 Update `docs/requirements/project-structure-and-modules.md`, whose "First slice" section says stages pass a report and a patch stored with the run, and verify with `grep` that no document still says so

## Workflow follow-up

- Release 2, outside this change: stop writing `run.output`, `run.patch` and `imported_change.patch`, and drop them.
- Archive the change after review.
