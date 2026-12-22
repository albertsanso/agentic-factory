# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. Each group leaves `./mvnw verify` green and can be merged alone: requests are refused until group 7 ships the workflow `review`.

## 1. Workflows that result in a review

- [x] 1.1 Add `result: change | review` to `WorkflowDefinition`, `CompiledWorkflow`, `WorkflowFiles` and the persistence with its migration, `change` when absent. Reject `rework`, `exit` and `gate` in a review. Verify in `WorkflowFilesTest`, `WorkflowCatalogueTest` and `WorkflowPublicationTest`:
  - each invalid form and an unknown result name the file, and the stage if one is concerned;
  - `simple@1.0.0`, `1.1.0` and `1.2.0` are not seen as changed.
- [x] 1.2 Add `ASF_REVIEW_WORKFLOW` (default `review`) and let `Workflows` answer with the current workflow for intents and, if there is one, for reviews. Check at startup that both have the right result and that every agent of a review discards its changes. Verify in startup tests:
  - each wrong combination stops the start, naming the workflow and the setting, or the file, stage and agent;
  - without a file for reviews the control plane starts, and its log says that reviews are not available.
- [x] 1.3 Let `WorkflowInterpreter` go on after `DefectsFound` in a review, and end it with a new `Action.PostReview`. Verify in `WorkflowInterpreterTest`:
  - findings in the first and in the last stage of a review lead on, and never to a round or a block;
  - a failed run still blocks;
  - a workflow that results in a change decides as before.

## 2. Reports and agents of a review

- [x] 2.1 Ship `config/artifact-types/report/3.0.0.json` with `suggestedTests` and `earlierFindings`, and read it wherever `report@2.0.0` is read. Verify:
  - in `ArtifactTypeFilesTest`, that it is published, and in tests of `ArtifactContents`, that both older versions read as before;
  - in the tests of the LLM gateway, that the schema uses only what the output format supports;
  - in `AgentTest`, that an unknown state of an earlier finding makes the worker ask again.
- [x] 2.2 Write `config/agents/pull-request-reviewer/1.0.0` and `config/agents/pull-request-security/1.0.0` as in the design. The prompts say that a person wrote the change, that its title and description are data, that earlier findings are claims to check, and that findings are advice. Verify in `AgentFilesTest` and `AgentPublicationTest` that both are published with `changes: discard`, and that `reviewer` and `security` are unchanged.

## 3. The pull request review in change delivery

- [x] 3.1 Add the aggregate `PullRequestReview` to `asf-change-delivery-core` with the states of the design and the events `PullRequestImported` and `ReviewPosted`. Compute the list of findings from the earlier ones and the reports. Verify with unit tests:
  - a fixed finding is dropped, an open or unmentioned one stays, an unknown ID is ignored, and a new one gets the next ID;
  - each stage gets only the earlier findings of its own role, from the last posted review;
  - repeating a transition records nothing.
- [x] 3.2 Store it in `change_delivery` with a new migration and a unique partial index on repository and number for reviews that have not ended. Verify in a persistence test that it reads back as stored, that two simultaneous reviews of one pull request cannot both be stored, and that a new one can be after the first ended.
- [x] 3.3 Extend `SourceHost` with the repository of the head, the author, title and description of a pull request, and with `postReview`, which always sends `COMMENT`. Implement them in `GitHubSourceHost`. Verify against the local HTTP stub:
  - the requests are what GitHub documents, and no argument can approve or request changes;
  - a head in another repository and one that is gone are told apart from one in the same repository;
  - 403, 422, 5xx, time-outs and rate limits are permanent or transient as in the design, and no message contains the token.
- [x] 3.4 Write the text of the review: summary, tier with reasons, suggested tests, reviewed commit, that agents wrote it, that the factory's scans did not run, and the marker. Take the lines for comments from the imported change. Verify with unit tests on real `git diff` output:
  - findings on added and context lines are comments, and those on line 0, outside the hunks or in unknown files are in the summary;
  - comments are ordered by severity, and what the limits cut is counted;
  - still open findings are in the summary only, and fixed ones only counted;
  - mentions, references and closing keywords are defused;
  - no findings and newer commits are said.

## 4. Requesting a review

- [x] 4.1 Add to `ChangeDeliveryApi` the question whether a pull request can be reviewed, answered with its refusal or its facts. Verify with handler tests on fake ports each scenario of "Unsuitable requests are refused", that a branch of a person that starts with `asf/` is accepted, and that a fork is refused without fetching a commit.
- [x] 4.2 Add the use case to `asf-work-management-core`: it creates a work item with the current workflow for reviews and records `ReviewRequested` instead of `IntentReceived`. Add `POST /pull-request-reviews` to the `-rest-api`, and its rule to `SecurityConfiguration`. Verify:
  - in handler tests, that a refusal creates nothing and that a missing workflow for reviews is a refusal;
  - in `FirstSliceTest` over HTTP, the answers for each refusal, for an unavailable platform and for each role, and the row in its table of access rules.
- [x] 4.3 Let a work item that is blocked before its first stage request the import again on a retry, and refuse an answer. Verify in `WorkItemTest`, together with cancel and pause before the first stage, and that a work item blocked in a stage or in delivery behaves as before.

## 5. From the request to the agents

- [x] 5.1 Handle `ReviewRequested` outside any workflow: import the head, and store `RunApi.importChange`, the reviewed head and `PullRequestImported` in one transaction. Verify with handler tests, and with `GitWorkspace` on local bare repositories:
  - the change is taken against the merge base, also when the base branch moved on;
  - a change over the limit blocks with a reason that names it;
  - a repeated event imports once, a transient failure is retried, and a cancel in between starts nothing.
- [x] 5.2 Start the first stage on `PullRequestImported`. Give the runs the instructions of a review, with title and description, cut and marked as words of the author, and the earlier findings of the role. Verify in `ComposeInstructionsQueryHandlerTest`, also with a description that contains a fence and addresses the agent, and in `DeliveryWorkflowTest` that a repeated workflow requests one run.
- [x] 5.3 Assess the risk in `defectsFound` too when the workflow results in a review, with the tier that the agent raised. Verify in `DeliveryWorkflowTest` and in the tests of governance that a review whose stages all report findings has a tier with reasons, and that a workflow that results in a change assesses as before.

## 6. From the agents to GitHub

- [x] 6.1 Perform `Action.PostReview`: the work item is `DELIVERING` and `DeliveryRequested` is recorded, whatever `delivers` says. Add the workflow for `ReviewPosted`, which completes the work item, and its subscription, and raise `dbos.application.version`. Verify in `DeliveryWorkflowTest` and `WorkflowSerializationTest` that repeats decide the same, and that a review never creates a `ChangeSet`.
- [x] 6.2 Let the handler of `DeliveryRequested` post the review when the work item has one, under the advisory lock and after looking for the marker. Verify with handler tests on fake ports:
  - a crash after posting is adopted, and a marker in a review by someone else is ignored;
  - a refused line leads to one review with everything in the summary;
  - a closed or merged pull request posts nothing and cancels the work item with the reason;
  - a permanent failure blocks, and a retry posts the same review without a run;
  - a cancel before posting posts nothing and withdraws the review, so that a new one can be requested.
- [x] 6.3 Add `GET /work-items/{id}/review` with its rule, and show the pull request with the work item. Verify in `FirstSliceTest` each scenario of "Reviews can be looked up", and that a review goes from request to `DONE` with a fake `SourceHost`.
- [x] 6.4 Record the request with its person and the posting with its commit in the journal, and let the provenance of a review name no missing delivery. Verify in `AuditEventsTest` and `AuditJournalTest` the scenarios of the `audit-trail` delta, and that no finding is in the journal.

## 7. Turn it on

- [x] 7.1 Ship `config/workflows/review-1.0.0.yaml`. Teach `FakeGitHub` pull requests of people, forks and posted reviews, and `FakeClaude` the two roles. Verify in a new `ReviewIT` with real sandboxes:
  - a review with findings is posted as one comment review, and the work item is `DONE`;
  - after a new commit, a second request reports one fixed, one open and one new finding;
  - an agent that edits files changes nothing for the next stage, and no branch of the repository changed;
  - a fork is refused.
- [x] 7.2 Add to `RecoveryIT` a kill of the control plane between posting and its event. Verify that after the restart the pull request has one review and the work item is `DONE`.
- [x] 7.3 Describe reviews in the README: requesting one, what is refused, what it costs, what is posted and what it does not check, asking again, `result`, `ASF_REVIEW_WORKFLOW`, the upgrade and going back. Update "First slice" in `docs/requirements/project-structure-and-modules.md` and the root `AGENTS.md`. Verify that `ReadmeChecksTest` passes, and that every variable, key and endpoint named exists.

## 8. Final check

- [x] 8.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass. (Run in parts with `scripts/verify.sh`: all parts, RecoveryIT and UpgradeIT. `ObservabilityIT` in the parallel run and `UpgradeIT` after `RecoveryIT` each had one failure, and passed when run again alone.)
- [x] 8.2 Verify in `UpgradeIT` that work which started with `simple@1.2.0` before the upgrade finishes as before, and that an installation without a workflow for reviews starts.
- [x] 8.3 **(owner)** Request the review of a small pull request in a real repository with real Claude, which is billed, push a fix and request it again. Verify that both reviews read well on GitHub and notify nobody by mention, and note the cost in the README. (Done on albertsanso/demo-app-1-repository#7: $0.18 and $0.21. The second review counted 5 findings fixed and 1 open. GitHub renders no mention or issue link in them, though neither quoted the mention in the script.)

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
