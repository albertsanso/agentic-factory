# Tasks

Before changing a module, read the `java-ddd-toolkit` skill and the module's `AGENTS.md`. Each task updates the `AGENTS.md` of the modules it changes. It also updates the README where it changes what people configure or call.

`deliver-pull-requests` must be archived before this change, because this change modifies its `change-delivery` spec. Only repositories with `github` change their behaviour, and the existing tests configure none outside `DeliveryIT`.

## 1. Work items in review

- [x] 1.1 Add to `WorkItem`, `WorkItemApi` and `WorkItemView`:
  - the status `IN_REVIEW`, with `inReview(run)`;
  - `revise` with the clarification kinds `REVIEW`, `CHECKS` and `CONFLICT`;
  - finishing on a merge, and cancelling with a reason on a closing;
  - pausing and resuming in review;
  - the block for used-up rounds, which keeps the first stage.

  Verify in `WorkItemTest`:
  - each scenario of the `work-item-recovery` delta, and the rows of the table in the design;
  - `revise` for another run, after a merge or a cancel, or a second time changes nothing;
  - `revise` counts a round only for checks without a review, and resets the rounds for a review;
  - a retry after used-up rounds runs the first stage with the failed checks.
- [x] 1.2 Store `IN_REVIEW`, the new clarification kinds and the flag of a pause in review in `asf-work-management-persistence`. Show `inReview` and refuse answers in review with 409 in `asf-work-management-rest-api`. Verify in `FirstSliceTest` over HTTP that a work item in review shows the status, and that pause, resume and cancel answer as in the delta.

## 2. Imported changes

- [x] 2.1 Add `importChange(workItemId, importId, change)` to the `api` of agent execution, with `threeWay` on the change. Store it in `agent_execution.imported_change`, and let `FindChangesQuery` return the newest of runs and imports. Verify:
  - in a persistence test, an import after a run, and a run after an import, are found in the right order;
  - repeating an import with the same ID stores it once;
  - `StageResults` ignores imports in its reports.
- [x] 2.2 Let `SandboxService` apply a starting change with `threeWay` through `git apply --3way --index`, leaving markers in the files instead of failing, and pass the flag through `asf-agent-execution-rest-api` and `asf-execution-rest-api`. Verify in `SandboxServiceTest`, and in `SandboxIT` with a real container:
  - a conflicting change leaves markers and the index unmerged;
  - a clean change applies as before;
  - the collected diff is taken against the new base.

## 3. Feedback in the workflow

- [x] 3.1 Add `Trigger.FeedbackReceived` and `Action.Revise` to `asf-orchestrator-core`, with the limit taken from the highest `max-rounds`. Verify in `WorkflowInterpreterTest`:
  - review, checks and conflict return to the first stage;
  - checks block once the rounds are used up, and also without any rework in the definition;
  - a review and a conflict never block.
- [x] 3.2 Let `ComposeInstructionsQuery` write reviews as the words of a person, naming the reviewer, checks as data in fenced blocks, and conflicts as a list of files. Replace `requestedChange` with the kind in the orchestrator's `Clarification`. Verify in `ComposeInstructionsQueryHandlerTest`, also with a log that contains a fence and text that addresses the agent.
- [x] 3.3 Add the workflows `feedbackReceived`, `pullRequestMerged` and `pullRequestClosed` with their subscriptions to `WorkflowStarter`. Let `delivered` call `inReview` when there is a pull request. Set `dbos.application.version` to `"6"`. Verify:
  - in `DeliveryWorkflowTest`, a repeated workflow decides the same, and a merge during a round cancels the runs and withdraws the gates;
  - in `WorkflowSerializationTest`, the new arguments survive DBOS.

## 4. Change sets follow their pull request

- [x] 4.1 Add to `ChangeSet` the statuses `REVISING`, `MERGED` and `CLOSED`, the imported head and base, the authors, the markers of returned feedback, `checkedAt` and the merge commit. Add the events `PullRequestFeedback`, `PullRequestMerged` and `PullRequestClosed`, and extend `SourceHost` with the reads in the design. Implement `CheckPullRequestCommand` and its handler in the order of the design, with the text of the feedback and its limits. Verify with unit tests on fake ports:
  - merge and closing in every status, and nothing after them;
  - each kind of feedback alone and together, and which ones count as a round;
  - feedback is not collected while `REVISING`, nor while the work item is not in review;
  - a review by someone without write access, an approval, a comment and the App's own review are ignored;
  - checks still running, an older head and an unlisted check are ignored, and a head is returned once;
  - a `null` `mergeable` decides nothing about conflicts;
  - two checks in a row return each piece of feedback once;
  - errors and rate limits change nothing;
  - the text is cut at its limits, and logs keep their end.
- [x] 4.2 Let the handler of `DeliveryRequested` update an open pull request as in the design. Let `withdraw` keep a branch with people's commits and do nothing after a merge or a closing. Add `authors`. Verify with unit tests on fake ports:
  - the commit of a round is the same each time it is built;
  - a crash after the push is adopted;
  - a refused merge and conflict markers block;
  - a retry delivers once people fixed the branch;
  - the digest check still applies.
- [x] 4.3 Add `V2` to `asf-change-delivery-persistence`, with the new columns and `change_delivery.feedback`. Let the import and the event be stored in one transaction. Verify in `FirstSliceTest`:
  - a check that fails after the import leaves neither the import nor the event;
  - two simultaneous checks of one pull request record the feedback once.

## 5. GitHub

- [x] 5.1 Add to `GitHubSourceHost` the calls in the table of the design, with ETags kept in memory, and the 403 of a missing permission reported once per repository. Verify against a local HTTP stub:
  - each request is what GitHub documents;
  - a 304 reuses the earlier answer;
  - a 403 on checks, statuses or logs, 5xx, time-outs and both kinds of rate limit are handled as in the design;
  - commits without a linked account return the author's name.
- [x] 5.2 Add to `GitWorkspace` the import of the branch and the update with its merges and non-forced pushes. Verify against local bare repositories:
  - an import without and with a conflict, and after people merged the base into the branch;
  - an update on top of `importedHead`, and a merge commit after a conflict;
  - a clean merge with a person's commit pushed during the round, and a conflicting one that leaves the branch unchanged;
  - leftover conflict markers;
  - a non-fast-forward push throws;
  - the token stays in the environment, as in `deliver-pull-requests`.

## 6. Authors and gates

- [x] 6.1 Add `github` to the users file, `--github` to `scripts/identities.sh add-user`, and the login to the authenticated principal. Verify:
  - a malformed login stops the control plane, naming the user;
  - `identities.sh` refuses a malformed login;
  - existing users files still load.
- [x] 6.2 Reject gate decisions by authors and committers, and by users without a login when people committed. Show the authors in `GET /work-items/{id}/gates`. Verify with unit tests in `asf-governance-core` and in `FirstSliceTest`, for each scenario of the `human-gates` delta.

## 7. The control plane follows pull requests

- [x] 7.1 Add the scheduler, `ASF_GITHUB_POLL_INTERVAL`, `ASF_FEEDBACK_MAX_CHARS` and `checks` in `config/repositories.yaml` to the control plane. Extend `GET /work-items/{id}/pull-request`. Verify:
  - an interval under 30 seconds and a malformed `checks` stop the start, naming the setting;
  - a check that throws does not stop the others;
  - in `FirstSliceTest`, with a fake `SourceHost` and a real `GitWorkspace`, a work item goes through review, a review, a red build and a conflict to merge, with the view as in the spec.

## 8. End to end

- [x] 8.1 Extend `FakeGitHub` as in the design. Verify in `DeliveryIT` with real sandboxes and `FakeClaude`:
  - a requested change, a failed check with its log, and a conflict each lead to one new commit on the same pull request;
  - a person's commit stays on the branch;
  - a merge makes the work item `DONE`, and a closing makes it `CANCELLED` with the branch kept;
  - failed checks that use up the rounds block the work item;
  - an approver who committed to the branch is refused.
- [x] 8.2 Add to `RecoveryIT` a kill of the control plane between the push of a round and its event. Verify that after the restart the branch has one new commit and the work item is `IN_REVIEW`.
- [x] 8.3 Check that no log of the five processes contains a token, and that a sandbox in a round after feedback cannot reach GitHub. Do this in `ContainmentIT`.

## 9. Documentation

- [x] 9.1 Update "Pull requests" in the README. Cover:
  - the new permissions of the App and accepting them;
  - polling, its interval, the rate limit and the number of pull requests it supports;
  - `IN_REVIEW`, what each kind of feedback does, and the rounds;
  - people's commits, conflicts and blocked updates;
  - `checks` and `github` in the users file;
  - that `url` must contain the base branch;
  - the upgrade and going back.

  Verify that every variable, key and endpoint in the README exists, and that no statement still says that a work item is done when its pull request opens.
- [x] 9.2 Correct "First slice" in `docs/requirements/project-structure-and-modules.md`, the rows on pull requests and CI in `docs/requirements/portal-screens.md`, the root `AGENTS.md` (the paragraph on delivery), and the `AGENTS.md` of the changed modules. Verify with `grep -rn "does not follow the pull request\|DONE. once the pull request\|is \`DONE\` once"` that no document contradicts the change.

## 10. Final check

- [x] 10.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass.
- [x] 10.2 Start the previous release with one work item `DONE` and its pull request open in `FakeGitHub`. Upgrade as the README describes, and verify:
  - that work item stays `DONE`, and its merge is recorded on the change set;
  - a new intent goes through review to merge.

  Then go back as described, and verify that a new intent is delivered as before.
- [ ] 10.3 **(owner)** Add the new permissions to the GitHub App, and accept them in the installation. Deliver one small intent to a real repository with real Claude, and let it go through one requested change and one red build. Verify that the commits, the pull request and the work item are as the README describes, and that merging makes the work item `DONE`.

## Workflow follow-up

- Archive `deliver-pull-requests` before this change, then archive this change after the review.
