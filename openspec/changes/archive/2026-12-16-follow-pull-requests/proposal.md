# Proposal

## Why

`deliver-pull-requests` ends when the pull request opens. After that, the factory sees no red builds, no review comments, no conflicts with a moved base branch and no commits that people push to the branch. The work item says `DONE` before anyone has reviewed or merged the change.

## What Changes

- **BREAKING** A work item whose pull request opens is `IN_REVIEW`, no longer `DONE`. It is `DONE` when the pull request is merged and `CANCELLED` when people close it unmerged. An empty change and repositories without `github` end `DONE` as before.
- The control plane polls GitHub for each open pull request of the factory. Nothing is exposed to GitHub: no webhook, no public endpoint, no secret.
- Feedback sends the work back to the first stage of its workflow, with the stages and gates after it:
  - a failed check of the latest commit, with its summary and the end of its log, marked as machine output; it counts as a rework round, and when the rounds are used up the work item is blocked;
  - a review that requests changes, from someone with write access, marked as the words of a person; like a request at a gate, it allows the full number of rounds again;
  - a conflict with the base branch; the next round starts from the head of the base branch, with the conflicts marked for the Coder to resolve.
- People may push to the branch. A round starts from what the branch holds, people's commits included. After the pull request opens, the factory adds commits on top (a merge commit after a conflict) and never forces a push.
- A person who authored or committed a commit of the change may not decide its gate. API users can name their GitHub login for this.
- The GitHub App also needs read access to checks, commit statuses and Actions logs.
- `GET /work-items/{id}/pull-request` shows whether the pull request is open, being revised, merged or closed, and when it was last checked.

Out of scope:

- webhooks; polling is enough for the first slice, and webhooks can shorten the delay later without changing behaviour;
- answering review comments on GitHub, re-requesting reviews, and updating a branch that only lags its base without a conflict;
- merging, which stays with people (`merge-low-risk-changes`);
- following pull requests that people opened (`assist-on-pull-requests`).

## Capabilities

### New Capabilities

- `pull-request-follow-up`: following a delivered pull request until it is merged or closed, and returning its feedback to the agents

### Modified Capabilities

- `change-delivery`: a work item is in review, not done, once its pull request opens; later rounds update the same pull request without forcing a push; the credentials also read checks and logs
- `human-gates`: authors and committers of commits in the change cannot decide its gate
- `rework-loop`: changes requested in a review on the pull request allow the full number of rounds again, as at a gate
- `work-item-recovery`: work in review can be paused and cancelled, and feedback that arrives during a pause waits for the resume

## Impact

- **Affected:**
  - `asf-change-delivery-core`: `ChangeSet` gets the statuses `REVISING`, `MERGED` and `CLOSED`, the observed head and the handled feedback; a new watcher; updates on top of the branch; the import of the branch.
  - `asf-change-delivery-api`: the events `PullRequestFeedback`, `PullRequestMerged` and `PullRequestClosed`, and `authors(workItemId)`.
  - `asf-change-delivery-adapter-github`: reading pull requests, reviews, checks, statuses, logs and commits; merges and non-forced pushes in `GitWorkspace`.
  - `asf-agent-execution`: an imported change becomes the starting point of the next run, and it can be applied with conflicts marked.
  - `asf-execution`: a sandbox can start from a change applied with `git apply --3way`.
  - `asf-work-management`: the status `IN_REVIEW`, the clarification kinds `REVIEW`, `CHECKS` and `CONFLICT`, and `github` in the users file.
  - `asf-orchestrator`: the trigger `FeedbackReceived`, and the workflows `feedbackReceived`, `pullRequestMerged` and `pullRequestClosed`. `dbos.application.version` becomes `"6"`.
  - `asf-governance-core`: refuse decisions by authors of commits.
  - `config/repositories.yaml` gets the optional `checks`, and the control plane gets `ASF_GITHUB_POLL_INTERVAL`.
  - `FakeGitHub` in the end-to-end tests gets reviews, checks, logs, merges and closings.
- **Roadmap phase:** 2
- **Depends on:** `deliver-pull-requests`, which must be archived first, because this change modifies its `change-delivery` spec.
