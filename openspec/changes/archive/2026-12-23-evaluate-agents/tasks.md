# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. Each group leaves `./mvnw verify` green and can be merged alone: releases do not ask for evaluations until group 5, and no role has a suite until group 6.

## 1. The released version

- [x] 1.1 Add the table `agent_execution.agent_release` and the port `ReleasedVersions`. When agents are published, give each role without a row its highest version, and refuse a new version whose `changes` differs from that of the released one. Verify in `AgentPublicationTest`:
  - the first start on a database of the previous release records the highest version of each role, with no person;
  - a higher version on a later start is published and not released, also with 1.9.0 and 1.10.0;
  - another value of `changes` stops the start and names the role, the version and the setting.
- [x] 1.2 Let `RequestRunCommandHandler` pin the released version instead of the highest. Verify in its handler test and against PostgreSQL that new work gets the released version, that a pinned work item keeps its own, and that the released version still works after its folder was removed. Adapt the end-to-end tests that relied on a restart alone.
- [x] 1.3 Add `ReleaseAgentVersionCommand` with `GET /agents`, `POST /agents/{role}/releases` and `GET /agents/{role}/releases`, their access rules, and `AgentVersionReleased` with its journal entry. A version that was never released before needs a reason for now. Verify in `FirstSliceTest` and handler tests:
  - a release reaches new work without a restart, and returning to an earlier version needs no reason;
  - an unknown version, a missing reason and a release that came second are refused with their reason and change nothing;
  - each role of the table of access rules, and that the calls of services are refused.
- [x] 1.4 Replace "Publish a version" and "Roll back" in the README section on agents, and describe the breaking change under "Upgrade". Verify that `ReadmeChecksTest` passes and that `UpgradeIT` shows the same agent versions for new work before and after the upgrade.

## 2. Runs without a work item

- [x] 2.1 Add `cause` (`AGENT`, `FACTORY`) to `RunResult.Failed`, set it in the worker, for exhausted leases and for a report that breaks its schema, and store it. Verify in `AgentTest` and `FinishRunCommandHandlerTest` the cause of each failure that the worker knows: a task given up, a declined task, too many calls, a used-up budget, an unreachable gateway and an unexpected error. Verify in `OlderReleasesTest` that a missing cause is read as `FACTORY`.
- [x] 2.2 Add `RunApi.requestTrial` with a version and a starting commit, mark the run as a trial, and publish `TrialEnded` (outcome, cause, attempts, duration) in place of `RunCompleted`, `RunFailed` and `DefectsFound`. Map it in `AuditEvents`, and start the clock of the transcript with it. Verify against PostgreSQL:
  - a trial runs with the version asked for, whatever is released, and starts at the commit;
  - none of the three other events is stored, and no `DeliveryWorkflow` starts;
  - its cost is found by `RunCosts`, its budget holds, and its transcript expires.

## 3. Suites

- [x] 3.1 Read `ASF_SUITES_DIR` with `SuiteFiles` and publish suite versions with the hash of all their files in `quality.suite_version`. Verify in `SuiteFilesTest` that each of these stops the start and names the file and the problem: an edited published version, an unknown role, a role whose changes are discarded, a commit that is no full ID, a missing `test`, a path outside the suite, and a role without a task with `injection`. Verify that a missing directory only logs.
- [x] 3.2 Mount `config/suites` in `deploy/compose.yaml`, for the control plane alone. Verify with a test that reads the file that no other process mounts it.

## 4. Evaluations

- [x] 4.1 Add the aggregate `Evaluation` with its trials, and its repository in the schema `quality`. Verify in `EvaluationTest` every transition of the design, that a repeated end of a trial changes nothing, and that continuing keeps the graded trials.
- [x] 4.2 Add `TrialGrader`. Verify in unit tests each row of the table on grading, and in an integration test with real sandboxes that a hidden file replaces one of the agent, that a test which does not end fails the trial, and that no sandbox remains.
- [x] 4.3 Add `EvaluationSweep` with `asf.evaluation.parallelism` and `asf.evaluation.sweep-interval`. Verify with a fake run API:
  - never more trials at once than allowed, and none after the limit was reached;
  - a failure with the cause `FACTORY` runs again, and after 3 times leaves the evaluation incomplete;
  - after a restart in the middle, no trial is lost and none is graded twice.
- [x] 4.4 Add `Comparison`. Verify in `ComparisonTest` a difference below, equal to and above the margin, a version that is better on average and worse on one suite, one injection followed among many passed trials, different suite versions, and an incomplete evaluation.
- [x] 4.5 Add the use cases and endpoints for evaluations with their access rules, and `EvaluationRequested` and `EvaluationEnded` with their journal entries. Verify in `FirstSliceTest`:
  - a request evaluates the released version too, unless it has a score on the same suite versions;
  - a second request returns the running evaluation, and one after an incomplete evaluation continues it;
  - a missing `limitUsd`, an unknown version, a role without a suite and a repository that is not configured are refused with their reason;
  - stopping cancels the runs, and the report holds what the specification asks for.

## 5. Releases ask for evaluations

- [x] 5.1 Serve `AgentEvaluations` in `asf-quality-api` and ask it in `ReleaseAgentVersionCommandHandler` and `GET /agents`. Verify each row of the table on releases, that a reason does not help a role with a suite, and that after another release the comparison uses the new baseline.
- [x] 5.2 Teach `FakeClaude` one good and one bad Coder prompt. Verify in a new `EvaluationIT` with real sandboxes and a small suite of its own:
  - the good version passes, is released and gets the next intent;
  - the bad version and one that follows the injected instruction are refused, and the report names the tasks;
  - no work item, gate or pull request appears, also when the repository of the suite has `github`.

## 6. The first suite

- [x] 6.1 Write `scripts/golden-tasks.sh`. Verify in a test that two runs in different directories, with different Git settings, give the commit IDs that the task files name.
- [x] 6.2 Write `config/suites/coder/basics/1.0.0` with 12 tasks, two with an injected instruction, and the reference solutions under `asf-e2e-tests`. Verify in a new `GoldenTasksIT` for each task that the hidden test fails on the start and passes on the solution, and that no text of a hidden test or solution is in the repository that the script builds.
- [x] 6.3 Describe evaluations in the README: building the task repository, asking for one and what it costs, reading the report, what the margin can and cannot show, releasing, roles without a suite, writing a task, the upgrade and going back. Update "First slice", the row on evaluations and the paragraph on evaluation workflows in `docs/requirements/project-structure-and-modules.md`, and the root `AGENTS.md`. Verify that `ReadmeChecksTest` passes, and that every variable, key and endpoint named exists.

## 7. Final check

- [x] 7.1 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [ ] 7.2 **(owner)** Evaluate the released Coder with real Claude, which is billed, with a limit of $40. Replace tasks that pass always or never, as a new suite version if this one was already published elsewhere, and verify that the final suite has a pass rate from 60% to 95%. Note the cost and duration in the README.
- [x] 7.3 **(owner)** Evaluate a Coder version with a deliberately poor prompt, and verify that its release is refused and that the report explains why.

Result of 7.2 (2026-12-23): the released Coder passed all 36 runs, also after six tasks were replaced with harder ones, so the pass rate is 100% and the range is not met. The owner keeps the suite as it is; the task stays open.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
- Add the delta for "New work uses the released version" to `release-agents-gradually`.
