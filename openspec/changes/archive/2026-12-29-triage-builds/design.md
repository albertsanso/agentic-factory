# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- `CheckPullRequestCommandHandler` returns failed checks of a head as soon as all have ended, once per head (`Follow.lastChecksHead`), and counts a round if no review came with them. It reads them with `SourceHost.checks`.
- `Check` knows only `completed` and `failed`. A `cancelled` check is therefore taken for passed, which is harmless on a pull request and wrong for deciding that main is green.
- After a rerun GitHub lists only the checks of the latest attempt for a commit, in the same check suite, and the workflow run has a higher `run_attempt`. Seen on the reruns of this repository (runs 50689270964 and 50608200744).
- Between two jobs that depend on each other, all checks that exist can be complete while the build goes on. Only the workflow run says that it has ended.
- Reviews of people's pull requests have the whole path that a diagnosis needs: a request, a preparation outside any workflow, a stage whose changes are discarded, one comment posted once (`PullRequestReview`, `ReviewPosting`).
- `RunApi.importChange` takes a base commit with an empty patch; trials start that way. The checkout is a full clone, so the agent can read the history.
- The credential of the App asks for `actions: read`. Running jobs again needs `actions: write`, which also allows starting workflows and deleting runs.
- GitHub allows a commit comment with *Contents: read*, and a comment review with *Pull requests: write*. The App has both.

Decided by the project owner on 2026-12-28: jobs are run again once and only where a repository opts in; main is diagnosed automatically where it opts in, pull requests on request; the diagnosis of main is a commit comment; nothing is repaired.

## Goals / Non-Goals

**Goals:**

- Only a repetition proves that a build is flaky. Nothing an agent says changes a round or a colour.
- One judgement of a failed build, used by followed pull requests, the watched branch and requests alike.
- Without the new settings, everything behaves as today.

**Non-Goals:**

- Statistics on flaky tests by name. A check is the smallest thing that is judged.
- Telling whether two failures of main have the same cause.
- Logs of CI systems other than GitHub Actions.

## Decisions

### 1. Settings per repository

```yaml
github: acme/my-service
checks: [build, test]     # exists; also says what counts for main
builds:
  watch: true             # diagnose the base branch when it breaks
  rerun: true             # run failed jobs again, once
```

Both are `false` by default, need `github`, and are read by `DeliveryConfiguration` into `DeliveryTarget`. Two repositories that watch the same branch of the same `github` stop the start. They are separate because running jobs again on main can repeat a deployment, and watching costs agent runs.

### 2. A failed build is judged in one place

`BuildJudge`, a domain service of `asf-change-delivery-core`, looks at one commit and answers `RUNNING`, `PASSED`, `UNDECIDED` (nothing ran, or something was cancelled and nothing failed), `REPEATING`, `FLAKY` or `BROKEN`. What it found about a failure is stored as a `BuildFailure`, one per GitHub repository and commit: failed checks, state, whether it was repeated, times.

```
all workflow runs and checks ended? --no--> RUNNING
  | failed checks that count?       --no--> PASSED, or FLAKY if a failure of this commit is stored
  v
rerun allowed, all failures are jobs of Actions, each run at attempt 1?
  | yes: store REPEATING, then ask GitHub --> REPEATING
  | no                                    --> BROKEN (repeated only if the attempt is above 1)
```

- `SourceHost.checks` gets the conclusion and the check suite of each check, and a new `builds(commit)` lists the workflow runs with status and attempt (`GET /actions/runs?head_sha=`). Without permission to read them, the checks alone decide, as today.
- The attempt number of GitHub is what prevents a second rerun, not our row: after a crash between the request and its record, the run is at attempt 2 or still running. A run that is still at attempt 1 ten minutes after the request is taken for not repeated.
- The rerun is `POST /actions/runs/{id}/rerun-failed-jobs`, for each run with a failed check that counts. It includes the jobs that depend on the failed ones. A 403 or 422 means not repeated; a missing permission is logged once.
- `failure` and `timed_out` can be repeated. `action_required` waits for a person and cannot.
- A job that ran for the first time in attempt 2, because the one before it had failed, and fails there is broken. It gets no attempt of its own.

*Alternatives:* a rerun in the sandbox, which has no network and is not the build; the word of an agent, which would let a guess skip a round; reading attempts of the past to find flaky builds that nobody asked about, which costs calls for a statistic.

### 3. Followed pull requests

`CheckPullRequestCommandHandler` asks `BuildJudge` in place of `failedChecks`. `BROKEN` returns the checks as today, with the words "failed again when it was repeated" if so. `REPEATING`, `FLAKY` and the others return nothing, so no round is counted and the work item stays `IN_REVIEW`; no change in the orchestrator is needed. Reviews and conflicts are collected as before and do not wait. `GET /work-items/{id}/pull-request` shows the `BuildFailure`s of its commits.

### 4. The watch follows one commit at a time

`WatchedBranch`, one per watched repository, holds the commit that is looked at, the last one that passed, and since which commit the branch is broken. `BuildWatchPoller` runs next to `PullRequestPoller` at `ASF_GITHUB_POLL_INTERVAL` and pushes `CheckBranchCommand` for each.

It keeps to a commit until it is judged, and only then takes the head. Otherwise a branch with a merge every few minutes would never be judged. It lets go of a commit that is `UNDECIDED` once there is a newer head, and of one that is still `RUNNING` after six hours, the limit of a job on GitHub. While the head itself is broken it is looked at again, so that a rerun by a person ends the broken period.

The first `BROKEN` records `BaseBranchBroken` with the commit and the last one that passed. Later ones record nothing until a commit is `PASSED` or `FLAKY`. A branch that is broken when it is first watched counts as breaking then.

### 5. Work management creates the work item

`BaseBranchBroken` reaches a subscription of the control plane, which pushes `RequestDiagnosisCommand` of work management. `POST /build-diagnoses {repository, pullRequest}` pushes the same command with a person. The ID of an automatic work item is derived from the event ID, as for the parts of requirements, so a repeated event creates one.

The requester of an automatic diagnosis is `factory`. Names of users are free, so the start is refused if a user has that name, but only when a repository is watched: nobody else needs to rename anybody.

A work item gets what it diagnoses (commit, and number and address of the pull request), and `WorkItemKind.DIAGNOSIS`. Blocked before its stage, a retry records `DiagnosisRequested` again, as for reviews. A unique partial index allows one unfinished diagnosis per pull request and one per watched branch.

### 6. Preparation, and flaky builds without an agent

```
DiagnosisRequested
  v
PrepareDiagnosisCommand, outside any workflow, and again at each poll while REPEATING
  | FLAKY  --> post "flaky", DiagnosisPosted without a run --> work item DONE
  | BROKEN --> import, DiagnosisPrepared --> stage diagnose --> DeliveryRequested
  v                                                               |
blocked, if it cannot be prepared        post, DiagnosisPosted <--+  --> work item DONE
```

`BuildDiagnosis` is a third aggregate of change delivery, with the states `REQUESTED`, `REPEATING`, `PREPARED`, `POSTED`, `FAILED` and `WITHDRAWN`. `PullRequestReview` stays as it is: its numbered findings and earlier reviews mean nothing here. The commit is fixed when the diagnosis is requested.

For main, the import is the failed commit with an empty patch. For a pull request it is its changes against the merge base, as for a review. The build on GitHub ran on a merge with the base branch, so the agent is told so, and that the base may have moved.

Stored with the diagnosis and given to the agent, each in a fence as data:

- the failed checks with their summaries and the last 1,000 lines, at most 24 KB, of the log of each, for at most five jobs; the names of the others. `SourceHost` gets the size as a parameter, and followed pull requests keep 200 lines and 8 KB;
- whether the failure repeated;
- for main, the commits since the last one that passed, at most 50, with their subjects and authors; for a pull request, its title and description.

### 7. The result `diagnosis` and its workflow

`WorkflowResult` gets `diagnosis` besides `change` and `review`. `config/workflows/diagnosis-1.0.0.yaml` has one stage, `diagnose` by `build-analyst`, and `ASF_DIAGNOSIS_WORKFLOW` (default `diagnosis`) names it for a new `WorkKind.DIAGNOSIS`. The interpreter treats it like a review: after the stage it posts. Rework, exit criteria, gates and agents that keep their changes are refused, and the one agent must produce a diagnosis. Without a file, requests are refused, and a watched repository stops the start.

*Alternative:* using `result: review`. The workflow of reviews could then be configured for diagnoses by mistake, and the definition would not show how the work ends.

### 8. An artifact type of its own

`diagnosis@1.0.0` has `cause` (`code`, `test`, `dependency`, `configuration`, `infrastructure`, `unknown`), `suspectedFlaky`, `explanation`, `evidence` (check, file, line, text), `suspectCommits` (ID and reason), `suggestedFix` and `tried`. Like a specification it is no report: other agents never read it, and an agent that writes one cannot answer `defects`. `unknown` is a result, and `blocked` only for an agent that cannot work at all.

`build-analyst` has `read_file` and `run_command` and `changes: discard`. Its prompt says to look for the first error in the log before reproducing, that the sandbox may lack what the build had, and that a suspicion of flakiness is only that.

`StageResults.diagnosis(workItemId)` gives it to change delivery. Commits that were not in the given list are dropped before anything is shown.

### 9. One comment

`DiagnosisText` writes the comment with `ReviewText.safe`: the cause, whether it repeated, explanation, evidence, commits to suspect without mentioning their authors, the fix, the failed checks with links, and that an agent wrote it. The flaky variant is written by the factory alone. For a pull request it goes through `postReview` with no line comments, which can only say `COMMENT`; for main through a new `commentOnCommit`. A marker with the work item ID and the lock of the work item make it one comment, as for reviews. A closed or merged pull request gets none.

The comment holds no log, only what the agent quotes. Everyone who can read the comment can read the log on GitHub.

### 10. A credential that can only run jobs

`SourceHost.rerun` gets its own installation token with `actions: write` and nothing else, asked for right before the call and used for nothing but the rerun. Every other call keeps `actions: read`. The App itself must have the permission *Actions: read and write*, which its owner accepts; an App without it answers 422, and the failure is not repeated.

### 11. Who is told

Channels gets the notice `BROKEN_BRANCH`, recorded from `DiagnosisPosted` of an automatic diagnosis with the GitHub login of the author of the commit. `Contacts` finds the user with that login. Without one, or without an account or access, the operators get it. `BLOCKED` goes to the operators when the requester is `factory`. A diagnosis that a person asked for uses today's messages. `NoticeText` writes repository, short commit and links, nothing of the agent.

### 12. Reading

`GET /build-failures?repository=<name>` lists the judged failures, newest first, at most 100; `GET /work-items/{id}/diagnosis` gives the commit, checks, diagnosis, state and address. Both follow `ProjectSeparation`, and each gets its rule in `SecurityConfiguration`. Rows older than 90 days are removed by the poller, except those of a commit that is still followed. The portal shows a diagnosis on the page of its work item. Requesting one stays an API call, as for reviews.

## Risks / Trade-offs

- [Running jobs again on main repeats a deployment or a publication] → Off by default, separate from `watch`, and the README names the risk. Only failed jobs and those that depend on them run.
- [A flaky defect in the code, such as a race, is hidden because the second run passes] → It is listed in `GET /build-failures` and on the pull request, and named in the comment of a requested diagnosis.
- [A truly broken pull request of the factory returns later by one build] → Accepted; a round costs more. Repositories choose.
- [`actions: write` in the App widens what a stolen App key can do] → Optional, only the control plane has the key, and tokens are asked for with the least that a call needs.
- [Watching spends money without a person] → Opt-in, one diagnosis per broken period, with the budget of the project. A branch that keeps changing colour gets one each time.
- [A second, different failure while main is already broken is not diagnosed] → Accepted; a person sees that main stays broken.
- [The sandbox cannot reproduce the failure] → The log and the history are the main evidence, and `unknown` with what was tried is a valid result.
- [Text in a log steers the agent] → It is fenced as data, and all that the agent can cause is a comment that says that an agent wrote it.
- [`url` is a mirror without the failed commit] → The work item is blocked with that reason, as for reviews.
- [More calls to GitHub: one per watched branch and look, two or three more while a build runs] → Unchanged answers are free through ETags. A judged commit that passed is not read again.

## Migration Plan

1. Let the old control plane finish its open workflows, as `dbos.application.version` changes.
2. Deploy `config/workflows`, `config/agents` and `config/artifact-types` with the new release, all five processes together. The first start adds the tables and columns and publishes workflow, agent and type.
3. Where wanted, change the permission *Actions* of the GitHub App to read and write, accept it in the installation, and set `builds` for a repository.

To go back, turn `builds` off, end or cancel every diagnosis, remove `diagnosis-1.0.0.yaml`, `build-analyst` and the type, and deploy the old release. It does not know the result `diagnosis`. A definition is read only for a work item that follows it, so the old release starts, but answers with an error for the finished diagnoses until the next upgrade. The README says so. The permission can be taken back at any time.

## Seen on GitHub (2026-12-29)

The reruns behave as assumed: `rerun-failed-jobs` raises the attempt of the run, and the checks of the latest attempt alone are listed.

One thing differs from what a reader may expect. A `BuildFailure` keeps the names of the checks that failed when it was first seen. A build in which one check passed when repeated and another failed again is `BROKEN` with both names, although only the one that failed again returns to the agents. `GET /build-failures` therefore does not tell which of the listed checks were flaky in a broken build.
