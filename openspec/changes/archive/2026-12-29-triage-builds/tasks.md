# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and registers new handlers in `BusConfiguration`. Each group leaves `scripts/verify.sh all` green and can be merged alone: groups 1 to 3 are useful by themselves, and diagnoses are refused until group 7 ships the workflow.

## 1. Reading builds

- [x] 1.1 Extend `SourceHost.Check` with its conclusion, check suite and address, let the caller give the size of a log, and add `builds(commit)` with status and attempt of each workflow run. Verify in `GitHubSourceHostTest` against the local HTTP stub: `cancelled` is neither passed nor failed, only the latest attempt of a check is seen, a missing permission is logged once and leaves the checks alone to decide, and followed pull requests still get 200 lines and 8 KB
- [x] 1.2 Add `rerun` with a credential of its own that asks for `actions: write` and nothing else. Verify in the same test: the permissions of each token that is asked for, that no other call uses this one, that 403 and 422 become "not repeated" and 5xx is transient, and that no message contains a token
- [x] 1.3 Read `builds.watch` and `builds.rerun` into `DeliveryTarget`. Verify in `DeliveryTargetsTest`: both are off without the key, and an unknown key, a value that is no boolean, `builds` without `github`, and two repositories that watch the same branch stop the start and name the repository

## 2. Flaky or broken

- [x] 2.1 Write `BuildFailure` and `BuildJudge` as in decision 2. Verify with unit tests on a fixed clock each answer of the judge and each scenario of "Failed builds are repeated once" and "Failures that cannot be repeated are broken", a build whose next job has not started yet, a job that runs first in attempt 2 and fails, and a crash before and after the request
- [x] 2.2 Store it with a new migration in `change_delivery`, unique by GitHub repository and commit, and record events for a repeated and a judged build. Verify in a persistence test with PostgreSQL that it reads back as stored, that two looks at the same time ask for one rerun, and that rows older than 90 days go unless their commit is still followed

## 3. Pull requests of the factory

- [x] 3.1 Let `CheckPullRequestCommandHandler` ask `BuildJudge`, and say in `FeedbackText` that a failure repeated. Verify in `CheckPullRequestTest` each scenario of "Flaky failures do not return to the agents", that a push during the repetition makes the new head count, and that the existing tests pass unchanged for a repository without `rerun`
- [x] 3.2 Show repeated and flaky checks in `GET /work-items/{id}/pull-request`, and add `GET /build-failures` with its rule in `SecurityConfiguration`. Verify in `FirstSliceTest` the answers, the access of each role and of a requester outside the project, and in `SeparationTest` that both operations are covered
- [x] 3.3 Teach `FakeGitHub` workflow runs with attempts and reruns, and verify in `PullRequestIT` that a flaky check of a delivered pull request starts no run and counts no round, and that one that fails twice returns to the Coder
- [x] 3.4 Describe `builds.rerun`, the permission, the risk for jobs that deploy, and `GET /build-failures` in the README. Verify that `ReadmeChecksTest` passes
- [x] 3.5 **(owner)** On a test repository with the permission accepted, let a flaky and a broken job run on a pull request of the factory. Verify that the rerun starts with the narrow credential and that both are judged right; write what differs into design.md (Done on albertsanso/demo-app-1-repository#12, into the branch `triage-main`. A job that fails on its first attempt only was rerun, judged flaky and returned nothing. With a second job that always fails, both were rerun, the build was judged broken and only that job went back to the Coder, as repeated. The rerun works only with the separate token, as the other one may only read Actions.)

## 4. Workflows that result in a diagnosis

- [x] 4.1 Add the result `diagnosis` to `WorkflowDefinition`, `CompiledWorkflow`, `WorkflowFiles` and `WorkflowFileText`, with the checks of decision 7, and keep it out of what projects choose and drafts build on. Verify in `WorkflowFilesTest`, `WorkflowCatalogueTest` and `WorkflowPublicationTest` that each invalid form names the file and the stage, and that no published version is seen as changed
- [x] 4.2 Add `WorkKind.DIAGNOSIS` and `ASF_DIAGNOSIS_WORKFLOW`. Verify in startup tests: a workflow with another result stops the start; without a file the control plane starts and logs it, unless a repository is watched
- [x] 4.3 Let `WorkflowInterpreter` post after the last stage of a diagnosis. Verify in `WorkflowInterpreterTest` that it posts after success, blocks after a failure, and that changes and reviews decide as before

## 5. The agent and what it writes

- [x] 5.1 Ship `config/artifact-types/diagnosis/1.0.0.json` and take it in `FinishRunCommandHandler`, with `StageResults.diagnosis`. Verify in `ArtifactTypeFilesTest`, the tests of the LLM gateway for the output format, `AgentTest` and the tests of `FinishRunCommandHandler`: a diagnosis is stored, `defects` with one fails the run, and no later run or list of reports shows it
- [x] 5.2 Write `config/agents/build-analyst/1.0.0` as in decision 8, with the rules on tool output and repository context of the other agents. Verify in `AgentFilesTest` and `AgentPublicationTest` that it is published with `changes: discard` and that the other agents are unchanged
- [x] 5.3 Give its runs the failed build in `ComposeInstructionsQueryHandler`. Verify in its test each part of decision 6, with a log, a commit subject and a description that hold fences and address the agent, and the limits of each

## 6. From a failed build to a comment

- [x] 6.1 Write `BuildDiagnosis` with its states, events and repository, and a unique partial index for unfinished ones. Verify with unit tests that repeating a transition records nothing, and in a persistence test that two requests at once store one
- [x] 6.2 Add to `ChangeDeliveryApi` whether a build can be diagnosed, and to `asf-work-management` the use case, `WorkItemKind.DIAGNOSIS`, its columns, the retry before the stage and `POST /build-diagnoses` with its rule. Verify in handler tests each scenario of "Unsuitable requests for a diagnosis are refused", and in `FirstSliceTest` the answers 202, 400, 409 and 503 and each role
- [x] 6.3 Prepare the diagnosis outside any workflow, and again at each poll while the build is repeated. Verify in handler tests: a flaky build is posted and done without a run, a broken one is imported once, a closed pull request cancels, a cancel in between starts nothing, and a transient failure is retried; with `GitWorkspace` on local bare repositories, that main starts at the failed commit
- [x] 6.4 Start the stage on `DiagnosisPrepared` and complete the work item on `DiagnosisPosted`, with and without a run, and raise `dbos.application.version`. Verify in `DeliveryWorkflowTest` and `WorkflowSerializationTest` that repeats decide the same
- [x] 6.5 Write `DiagnosisText` and `commentOnCommit`, and post on `DeliveryRequested`. Verify with unit tests that mentions, references and closing keywords do nothing and unknown commits are dropped, and in handler tests each scenario of "A diagnosis is one comment", newer commits and a closed pull request
- [x] 6.6 Add `GET /work-items/{id}/diagnosis` with its rule. Verify in `FirstSliceTest` a posted, a flaky and a failed one, and 404 for other work items
- [x] 6.7 Record the events in `AuditEvents`. Verify in `AuditEventsTest` and `AuditJournalTest` the scenarios of the `audit-trail` delta, that no text of a diagnosis or log is in the journal, and that provenance names no missing delivery

## 7. Requests turned on

- [x] 7.1 Ship `config/workflows/diagnosis-1.0.0.yaml`, teach `FakeClaude` the role and `FakeGitHub` commit comments. Verify in a new `BuildTriageIT` with real sandboxes: a requested diagnosis is one comment review, a flaky build gets its comment without a run, an agent that edits files changes nothing, and a fork is refused
- [x] 7.2 Show a diagnosis on the page of its work item in the portal, with the words of the agent marked. Verify in `work-items.test.tsx`, with examples that `FirstSliceTest` compares, and in `PortalIT`
- [x] 7.3 Describe requests in the README: asking, what is refused, what is posted, cost, `ASF_DIAGNOSIS_WORKFLOW`, the upgrade and going back. Verify that `ReadmeChecksTest` passes

## 8. The watched branch

- [x] 8.1 Write `WatchedBranch`, its table, `CheckBranchCommand` and `BuildWatchPoller`. Verify with unit tests on a fixed clock each scenario of "The base branch is watched on request of the configuration", a branch that is broken at the first look, a build that never ends, and that one failing repository does not hold up the others
- [x] 8.2 Create the work item from `BaseBranchBroken` with the requester `factory`, and refuse a user of that name while a branch is watched. Verify in handler and startup tests that a repeated event creates one work item, and that the name is free without a watched branch
- [x] 8.3 Add the notice `BROKEN_BRANCH` and send `BLOCKED` of such work to the operators. Verify in `NoticeKeeperTest` and `NoticeTextTest` each scenario of the `notifications` delta, and that nothing of the diagnosis is sent
- [x] 8.4 Verify in `BuildTriageIT` that main breaks, gets one comment on the failed commit, stays broken without a second one, passes, and gets another when it breaks again; and with `FakeSlack` who is told
- [x] 8.5 Add to `RecoveryIT` a kill of the control plane between asking for a rerun and recording it, and between posting and its event. Verify one rerun and one comment
- [x] 8.6 Describe `builds.watch` in the README, and update "First slice" in `docs/requirements/project-structure-and-modules.md` and the root `AGENTS.md`. Verify that `ReadmeChecksTest` passes, and that every variable, key and endpoint named exists

## 9. Final check

- [x] 9.1 Try the way back of the design once by hand on a Compose installation: a finished diagnosis, then the release from before this change (`UpgradeIT` tags one build twice, so it cannot show this). Verify that the old release starts and works on an intent, and that the README names what it cannot answer (Done with Compose, the images of `3e9caef` and of this change, a fake GitHub and a fake Claude, from a temporary test that is not kept. After a finished diagnosis, `deploy/upgrade.sh` to the old images: it started and finished an intent, and its lists and figures answered. Only the diagnosis itself failed: 500 for its work item, and no `/diagnosis`. After coming forward both answered again. Slack and a watched branch were not part of it.)
- [x] 9.2 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass
- [x] 9.3 **(owner)** Watch the main branch of a real repository with real Claude, which is billed, and break it once. Verify that the diagnosis names the cause, and note the cost in the README (Done on albertsanso/demo-app-1-repository on the branch `triage-main`, which stood in for `main`: `main` needs a pull request with an approving review. The comment on commit 1e696e9 named the heading that was renamed, the check and the commit, and mentioned nobody. 2 calls, $0.07.)

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
