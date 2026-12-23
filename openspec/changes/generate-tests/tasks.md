# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. Each group leaves `./mvnw verify` green and can be merged alone: requests are refused until group 5 ships the workflow `tests`.

## 1. A workflow per kind of work

- [x] 1.1 Replace the choice by result with `WorkKind` in `WorkflowCatalogue`, `FindCurrentWorkflowQuery` and `Workflows`, and `currentReview()` with `current(WorkKind)`. Verify that `WorkflowCatalogueTest`, `WorkflowPublicationTest` and `RequestReviewCommandHandlerTest` pass with unchanged messages for intents and reviews.
- [x] 1.2 Add `ASF_TESTS_WORKFLOW` (default `tests`) for `WorkKind.TESTS`. Warn about approver roles that nobody has in every configured workflow. Verify in startup tests:
  - without a file the control plane starts, and its log says that tests cannot be requested;
  - a workflow that results in a review stops the start, naming the workflow and the setting.

## 2. The checks

- [x] 2.1 Add `TEST_ONLY` and `COVERAGE_GAIN` to `QualityCheck` with hyphens in their labels, and leave out the line about findings for them in `Verifier`. Verify in `WorkflowFilesTest` and `VerificationTest` that both can be named, that the four existing labels are unchanged, and that a check nobody implements still cannot pass.
- [x] 2.2 Read the optional `test-code` of `config/quality.yaml`, and ship it with `**/src/test/**`. Verify in `QualityFileTest` that a file without it is accepted as before, and that a malformed pattern stops the start and names the file and the key.
- [x] 2.3 Add `importedChange` to `StageResults`, and implement `test-only` as a criterion. Verify with unit tests on real `git diff` output:
  - edited, added, deleted, binary and moved product files, build files, links and submodules are named and do not meet it;
  - tests, test data and an empty change meet it;
  - a file equal to the last imported change is ignored, and one that was edited further is not.
- [x] 2.4 Implement `coverage-gain` in `CoverageCheck` as in the table of the design, and extend the startup rule for intents. Verify in `CoverageCheckTest`:
  - each row of the table, with a time-out as well as an exit code;
  - a gain below 0.1 % is met and visible in the lines;
  - `tests` and `min-coverage` without `coverage-gain` behave as before, a failing build included.
- [x] 2.5 Refuse at startup a workflow for tests without `test-only`, or with an agent that keeps its changes in a later stage. Verify in `WorkflowCatalogueTest` that each names the workflow, the setting and the problem.

## 3. Requesting tests

- [x] 3.1 Add `CoverageSupport` to `asf-quality-api` and serve it from the settings of the repositories. Add the use case to `asf-work-management-core`. Verify in handler tests:
  - each refusal of the design creates nothing and names its reason;
  - an accepted request creates a work item with the workflow for tests and records `IntentReceived` with the requester;
  - paths with `..`, a leading `/`, control characters or more than 200 characters are refused, and `.` is accepted for the whole repository.
- [x] 3.2 Add `POST /test-generations` to `asf-work-management-rest-api` and its rule to `SecurityConfiguration`. Verify in `FirstSliceTest` the answers 202, 400, 409 and 503, each role, and the row in its table of access rules.

## 4. Showing the result

- [x] 4.1 Add `GET /work-items/{id}/reports` to `asf-agent-execution-rest-api` with its access rule. Verify in `FirstSliceTest` that it shows the latest report per stage with its findings, an empty list before the first one, 404 for an unknown work item, and the access of each role.
- [x] 4.2 Add the criteria to `VerificationRecord`, and the section `Coverage` to `PullRequestDescription`. Verify in its tests that the values are shown only if `coverage-gain` was checked, and that the description of other work is unchanged.

## 5. Turn it on

- [x] 5.1 Write `config/agents/test-writer/1.0.0` and `config/agents/test-reviewer/1.0.0` (`changes: discard`), both with `report@2.0.0`. The prompts say what the design does about defects, failing tests, product code, an empty result and a path that does not exist, and carry the rules on tool output and repository context of the other agents. Verify in `AgentFilesTest` and `AgentPublicationTest` that both are published and the existing agents are unchanged.
- [x] 5.2 Ship `config/workflows/tests-1.0.0.yaml`, and teach `FakeClaude` the two roles. Verify in a new `TestGenerationIT` with real sandboxes and the fake GitHub:
  - tests that raise the coverage become a pull request that shows both values, without a gate;
  - a changed product file returns to `write` with its name, and blocks after the last round;
  - a failing test returns to `write` and does not block at once;
  - a reported defect is in the description, and without any passing test the work item is `DONE` and the defect is in its reports;
  - after a person pushed product code and requested changes, the next round is delivered.
- [x] 5.3 Describe requests for tests in the README: asking, what is refused, `coverage` and `test-code` for other languages, what the factory checks, defects, reading reports, `ASF_TESTS_WORKFLOW`, the upgrade and going back. Update "First slice" in `docs/requirements/project-structure-and-modules.md` and the root `AGENTS.md`. Verify that `ReadmeChecksTest` passes, and that every variable, key and endpoint named exists.

## 6. Final check

- [x] 6.1 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass, and that `UpgradeIT` covers an installation without a workflow for tests and without `test-code`.
- [ ] 6.2 **(owner)** Request tests for one path of a real repository with real Claude, which is billed. Verify that the pull request holds only tests, that they are worth merging and that the coverage shown is right, and note the cost in the README.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
