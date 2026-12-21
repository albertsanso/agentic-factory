# Tasks

The types of a patch change in one step across the modules (group 2), so that the build is green after each group. Tests that carry a patch use a file with the byte `0xE9`, not ASCII only.

## 1. Artifact type with raw content

- [x] 1.1 Let `asf-knowledge-core` support types with the keyword `x-content-media-type`: `StoreArtifactCommandHandler` validates the attributes against the schema and leaves the content alone. Verify with unit tests: the schema can be published, bytes that are not UTF-8 are stored unchanged, a missing or extra attribute is rejected, and JSON types are validated as before
- [x] 1.2 Add `config/artifact-types/change-set/2.0.0.json` (decision 2) and verify that the control plane publishes both versions (`FirstSliceTest` or the test of `ArtifactTypeFiles`)
- [x] 1.3 Document raw types in the "Artifacts" section of README, in `StoredArtifact`, and in the `AGENTS.md` of `asf-knowledge` and `asf-knowledge-core`, and verify that none still says that all content is UTF-8 JSON

## 2. Patches as bytes

- [x] 2.1 Add `Patch` to `asf-platform-kernel` (decision 1) with a line in its `AGENTS.md`, and verify with `PatchTest`: equality by content, no shared array, `isBlank`, and a `toString` without content
- [x] 2.2 Use `Patch` in `Changes`, `ChangeSet`, `CodeChange`, `RunChanges`, `ImportedChange` and delivery's `Workspace` port, with all callers and tests; the HTTP contracts follow in group 3 and may convert as UTF-8 until then. Verify that `CodeChangeTest` pins a digest computed by the previous release and that `./mvnw test` passes
- [x] 2.3 Keep output as bytes in `Processes`, add the raw way to run a program to `ContainerRuntime` and `DockerRuntime`, and use it in `SandboxService` for `git diff` and `git apply`; remove the check for U+FFFD (decision 5). Verify with `ProcessesTest` (raw round trip, truncation flagged) and `SandboxServiceTest`, and in `SandboxIT` that an ISO 8859-1 file and a UTF-8 file with U+FFFD are collected from one sandbox and are byte-identical in a second one that starts from the change
- [x] 2.4 Keep the diff as bytes in `GitWorkspace` for `push`, `importBranch` and `update`, remove `nonUtf8Files`, and stop keeping output beyond the limit. Verify in `GitWorkspaceTest` and `GitWorkspaceRoundsTest` that an ISO 8859-1 file is pushed, imported and updated with the same bytes, also with a conflict; this replaces the test that expects a refusal
- [x] 2.5 Read bytes in `PatchReader` (decision 6). Verify in `PatchReaderTest` with patches that Git wrote: an ISO 8859-1 file is readable with the right line counts, a hunk header with `Å` is readable, an unquoted UTF-8 path is matched by its rule, an unquoted path that is not UTF-8 makes the patch unreadable

## 3. Raw bytes between processes

- [x] 3.1 Serve and read `GET /sandboxes/{run}/{attempt}/changes` as `application/octet-stream` with `X-Base-Commit` in `SandboxController` and `HttpSandboxClient`. Verify with a new test of client and controller over HTTP: bytes unchanged, an empty patch differs from a sandbox that is gone, and the reason of each error status arrives
- [x] 3.2 Replace `POST /sandboxes` by `PUT /sandboxes/{run}/{attempt}` (decision 4) in controller, client and the `SecurityConfiguration` of execution. Verify with the test of 3.1 (with a start, without one, body without `X-Base-Commit` refused) and with `SecurityConfigurationTest` (tool gateway only, `POST` gone)
- [x] 3.3 Serve and read `POST /runs/{id}/attempts/{n}/start` as `application/octet-stream` with `X-Base-Commit` and `X-Three-Way` in `RunAccessController` and `HttpRunAccess`. Verify over HTTP: bytes unchanged, 204 and 409 as before, and an empty patch is a change
- [x] 3.4 Return bytes as `text/x-diff` from `GET /work-items/{id}/changes`. Verify in `FirstSliceTest` that the body equals the stored patch and `X-Change-Digest` its digest
- [x] 3.5 Remove the JSON tests of `ChangeSet` and `CodeChange` from `OlderReleasesTest`, as neither travels as JSON any more, and verify that no JSON contract holds a `Patch` (search the `-rest-api` and `-client` modules)

## 4. Storage

- [x] 4.1 Write change sets as `change-set@2.0.0` in `RunArtifacts`, and read both versions in `StageReports` and `ArtifactContents`. Verify with unit tests for both versions and an unknown one, and in `FirstSliceTest` that a change with the byte `0xE9` comes back equal from `StageResults` and that repeating an import stores nothing
- [x] 4.2 Stop writing `run.patch`, `run.base_commit` and `imported_change` (decision 3): remove the changes from `Run`, its JPA entity and mappers, and `RunRepository.importChange`; add no migration. Verify that `ArtifactMigrationTest` still passes with its old rows and that the tests which counted rows of `imported_change` count artifacts
- [x] 4.3 Verify in a control-plane test that a work item whose latest change set is `change-set@1.0.0` starts its next run from it, and that an approval of its digest still allows the delivery
- [x] 4.4 Update the `AGENTS.md` of `asf-agent-execution` and its `-api`, `-core`, `-persistence`, `-rest-api` and `-client` modules where they describe the patch, and verify that they match the code

## 5. Configured limit

- [x] 5.1 Add `asf.max-change-size` (`ASF_MAX_CHANGE_SIZE`, default `20MB`) to execution and pass it to `SandboxService`; the reason of a refusal names the limit. Verify with `SandboxServiceTest` (at the limit, one byte over) and a test that the process refuses 0 and 101 MB with an error that names the setting
- [x] 5.2 Add the same setting to the control plane and pass it to `GitWorkspace`. Verify with `GitWorkspaceRoundsTest` (at the limit, one byte over) and the same test of invalid values
- [x] 5.3 Pass `ASF_MAX_CHANGE_SIZE` to both processes in `deploy/compose.yaml`. Document it in README (settings, "Artifacts") with the advice to set both alike, and in the `AGENTS.md` of `asf-execution-core`, `asf-execution-runtime` and `asf-change-delivery-adapter-github`. Verify that `git grep '5 MB'` finds no current documentation of the old limit

## 6. End to end

- [x] 6.1 Add a `DeliveryIT` case with `FakeClaude`: the coder changes an ISO 8859-1 file and adds text so that the change is over 5 MB, and the tester's command compares the SHA-256 of the file. Verify that the work item is done and that the downloaded patch applies to its base commit with the same bytes
- [x] 6.2 Add a `PullRequestIT` case: a person commits an ISO 8859-1 file to the branch and requests changes. Verify that the round is pushed on top and the file on the branch has the same bytes
- [x] 6.3 Add the upgrade note to README (all processes together, no migration, what going back needs; see the Migration Plan in design.md), correct the note on releases with artifacts that says the old columns are still written, and update "First slice" in `docs/requirements/project-structure-and-modules.md`. Verify that both name `change-set@2.0.0` and the 20 MB default
- [x] 6.4 Run `./mvnw clean verify` and verify that everything passes

## Workflow follow-up

- Archive the change after review, which syncs `specs/artifact-store` into `openspec/specs/`.
- Run `python3 openspec/roadmap.py` after archiving.
