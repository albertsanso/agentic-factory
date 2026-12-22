# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- `SubmitIntentCommandHandler` gives every work item `workflows.current()`, one configured workflow.
- `IntentReceived` starts the first stage at once, on the default branch of the repository.
- `Action.Complete` requests delivery for every repository with `github`. A review that ended this way would push the person's own change as a new pull request.
- `WorkflowInterpreter` blocks a work item when a stage reports defects and has no `rework`, and `exit` criteria need `rework`.
- `Workspace.importBranch` turns a branch into a change against its merge base, and `RunApi.importChange` makes it the starting point of the next runs. Both exist for the feedback on the factory's own pull requests.
- An agent with `changes: discard` cannot alter what the next stage sees.
- `asf-change-delivery` is the only context with the credentials of the GitHub App, and works outside any DBOS workflow because GitHub and Git are slow.

## Goals / Non-Goals

**Goals:**

- Reuse the lifecycle, recovery, budgets and journal of work items, without a second kind of aggregate for work.
- Nothing in a review can push, approve or merge, by construction and not only by prompt.
- `simple` and the work that runs with it behave as before.

**Non-Goals:**

- Recognising a finding by code across commits.
- Criteria that report without sending work back, which the factory's scans would need here.
- Starting work from anything but the API.

## Decisions

### 1. The definition says what the work results in

A definition gets the optional setting `result: change | review`, default `change`. `config/workflows/review-1.0.0.yaml` has `result: review` and the stages `review` and `security`. `WorkflowInterpreter` then decides without knowing the engine:

- `DefectsFound` in a review goes on as after a success: findings are the result;
- the end of the last stage gives a new action, `Action.PostReview`, in place of `Action.Complete`.

A review definition with `rework`, `exit`, `gate` or an agent that keeps its changes is invalid. The control plane checks the last point at startup, where it knows both the workflows and the agent versions.

Published definitions have no `result`; they are read as `change`, so their content stays equal and they need no new version.

*Alternatives:* a type on the work item, with branches in the orchestrator. The definition would then not show how the work ends, and two sources could disagree. Letting the last agent post through a tool would give an agent a way to write to GitHub.

### 2. One workflow per kind of request

`ASF_WORKFLOW` stays the one for intents (`simple`). A new `ASF_REVIEW_WORKFLOW` (`review`) names the one for reviews. `Workflows` answers with the current one for each. If the one for reviews has no file, the control plane starts and refuses requests: installations with their own `config/workflows` keep working after the upgrade.

*Alternative:* the caller names the workflow. That makes it possible to pair a request with a workflow that cannot serve it, and is not needed for two kinds.

### 3. A request is checked at once, the import comes later

```
POST /pull-request-reviews {repository, pullRequest}
  | ask GitHub: exists, open, same repository, not of the factory   --> refuse
  | ask the database: no review of it in progress                   --> refuse
  v
work item RECEIVED, event ReviewRequested
  v
change delivery, outside any workflow: import the head              --> block
  | RunApi.importChange, event PullRequestImported (one transaction)
  v
stage review --> stage security --> PostReview
  v
work item DELIVERING, event DeliveryRequested
  v
change delivery, outside any workflow: post the review              --> block
  | event ReviewPosted
  v
work item DONE
```

The checks are a few REST calls, so the caller learns about a mistake immediately. The import clones and may take long, so it follows the pattern of delivery: an event, a handler outside any workflow, and an event that starts the next short workflow. The head is fixed at the import.

The endpoint is in `asf-work-management-rest-api`, which asks `ChangeDeliveryApi` whether the pull request can be reviewed. Its rule in `SecurityConfiguration` admits `requester` and `operator`.

"In progress" is guarded by a unique partial index on repository and number for reviews that have not ended, not only by the check, so that two simultaneous requests cannot both pass.

### 4. A fork is a pull request whose head is in another repository

GitHub names the repository of the head. If it is another one, or is gone, the request is refused. Whoever pushed a branch in the repository itself had write access.

*Alternative:* checking the author with `canWrite`. The author of a pull request is not always the one who pushed its commits, and a trusted author can open one from a fork that others may push to.

A pull request is the factory's if a `ChangeSet` has its number. The branch prefix `asf/` alone would also match branches of people.

### 5. A `PullRequestReview` in change delivery

A new aggregate, one per work item, in the schema `change_delivery`: repository, number, reviewed head, state (`REQUESTED`, `IMPORTED`, `POSTED`, `FAILED`, `WITHDRAWN`), address of the posted review, and its findings with their state. `ChangeSet` stays as it is: it is about a branch that the factory owns, and nearly none of its states apply.

The work item uses `DELIVERING` while the review is posted. Retry, cancel and `DeliveryFailed` then work without a new status, and `DeliveryRequested` is handled by whichever of the two aggregates the work item has. If the pull request was closed or merged, the work item ends as it does for a closed one today, with the reason.

A failed import blocks a work item that has no stage and no run yet. `WorkItem.retry` cannot handle that today, as it requests a stage: it must request the import again. `answer` is refused then, as no agent would read it.

### 6. Own agent roles and a new report type

The roles are `pull-request-reviewer` and `pull-request-security`, with `changes: discard` and the tools of today's `reviewer` and `security`. They produce `report` 3.0.0, which adds to 2.0.0:

- `suggestedTests`;
- `earlierFindings`: for each finding it was given, its ID, `fixed` or `open`, and a reason.

*Alternative:* new versions of `reviewer` and `security`. New work of `simple` uses the highest version of a role, so that would change `simple` too. The prompts also differ: today's say that other agents made the change, and that defects go back to a Coder.

There is no field for a risk summary. The tier with its reasons from the risk assessment, which agents can only raise, is what the review shows.

Today `DeliveryWorkflow` assesses the risk after a stage succeeded or was verified, not after it reported defects. In a review it must do so in both cases, or a pull request with findings would have no tier; what an agent raised must count then too.

### 7. Earlier findings are given as claims

Each posted finding gets an ID within the pull request. A new request copies the open findings of the last posted review; each stage gets those that its own role reported. After the run the factory, not the agent, computes the new list: earlier ones marked `fixed` are dropped, all others stay open, new ones are added. An unknown ID is ignored.

*Alternative:* a fingerprint from file, line and text. Lines move with every commit and agents word the same problem differently, so it would report old findings as new. A single long-lived work item per pull request was also considered; it needs a waiting state and polling to learn when the pull request ends.

### 8. One comment review, posted once

`SourceHost` gets `postReview`, which always sends the event `COMMENT`: no parameter can make it approve or request changes. Summary and line comments go in one call, so there is no half-posted review.

- **Lines:** GitHub refuses the whole review if one comment is on a line that the diff does not show. The lines are therefore taken from the imported change, and other findings go in the summary. If GitHub still refuses a line, everything goes in the summary.
- **Order:** by severity. The number of line comments and the length of the text are limited; what is cut is counted in the summary, and all of it stays readable at the work item.
- **Once:** the text ends with an invisible marker that holds the work item ID. Before posting, the reviews of the pull request are read; one by the App with that marker counts as posted. An advisory lock per work item keeps two attempts from posting at once.
- **Text:** mentions, references and closing keywords are defused as in the description of a pull request.

### 9. The pull request's text is data

The instructions of a run name the pull request and are written by the factory. Title and description are passed beside them, cut to a limit and marked as words of the author, like feedback from GitHub is today. Comments and earlier reviews by people are not passed.

## Risks / Trade-offs

- [Text or code of a pull request steers the agents, and so a comment under the name of the factory] → Forks are refused, the text is marked as data, and the review can only comment. A misleading comment remains possible; the review says that agents wrote it.
- [An agent wrongly calls a finding fixed] → Accepted: the review is advice and holds nothing. What an agent does not mention stays open.
- [Weak findings cost people time and trust] → Only on request, one review at a time per pull request, ordered by severity. Quality is measured by `evaluate-agents`.
- [Secrets and vulnerable dependencies are found only if an agent notices them] → The summary says that the factory's scans did not run. Adding them needs criteria that only report.
- [The `url` of a repository is a mirror that lacks the merge base] → The sandbox cannot start and the work item is blocked with that reason. The README already asks for a current mirror.
- [Cancelling after GitHub accepted the review] → GitHub does not delete submitted reviews. The work item is cancelled and the review stays.
- [Reviewing costs as much as two stages of `simple`] → The budget of the work item applies as to any other.

## Migration Plan

1. Let the old control plane finish its open workflows, because `dbos.application.version` changes.
2. Deploy `config/workflows`, `config/agents` and `config/artifact-types` with the new release. All five processes go together if the contract of a run changes.
3. The first start adds the new table and publishes the workflow, agents and report type. The GitHub App keeps its permissions: *Pull requests: read and write* covers reviews.

To go back, first let reviews end or cancel them: the old release does not know the workflow setting `result`. Then remove `review-1.0.0.yaml` and the two roles, and deploy the old release.
