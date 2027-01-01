# asf-change-delivery-api

Contracts of the delivery of a change as a pull request.

## Contents

- `ChangeDeliveryApi`: `delivers(repository)` (whether a repository has pull requests), `namesChecks(repository)` (whether its settings name the checks that count), `withdraw(workItem)`, `find(workItem)` and `authors(workItem)` (who wrote the commits that people pushed to the branch)
- `ChangeDeliveryApi.branchHead` (`BranchHead`) and `branchChange` (`BranchChange`): what the branch of an open pull request holds, commits of people included; the second reads from the platform
- `PullRequestView`, `DeliveryStatus`: what the HTTP answer and the callers see (`REQUESTED`, `OPEN`, `REVISING`, `FAILED`, `WITHDRAWN`, `EMPTY`, `MERGED`, `CLOSED`), with the head, the merge commit, the time of the last check and the feedback returned
- `PullRequestOpened`, `DeliveryFailed`, `PullRequestFeedback` (with `FeedbackKind`), `PullRequestMerged` (with `mergedBy`, the login of the account that merged it, null when the platform names none), `PullRequestClosed`: the events that the orchestrator subscribes to
- `ReleaseSignOffs` (whether a release waits and who can sign it, for channels) and `ReleaseRecords` (the release of a work item, for provenance); the events of releases, which carry no text
- `ChangeDeliveryApi.outcomes` (`PullRequestOutcome`): how the pull requests of many work items ended, for figures; `peopleCommitted` is null if it is not known
- `ChangeDeliveryApi.reviewability` (`Reviewability`), `openReview` and `review` (`ReviewView`): for the reviews of pull requests of people
- `PullRequestImported`, `ReviewPosted`: events of a review

## Rules

- Events are matched by their simple class names, so renaming one strands pending ones.
- `PullRequestOpened` has no number or url when the change was empty: the work item is done without a pull request. With them, it is recorded again after every round that updates the pull request.
- `PullRequestFeedback` names the delivered run that the work item waits for, so that a late or repeated event changes nothing.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: the other submodules of this context, `asf-orchestrator-dbos`, `asf-governance-core`, `asf-work-management-core`, `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `PullRequestIT` (`asf-e2e-tests`).

## Builds

`diagnosability`, `openDiagnosis` and `diagnosis`; the events `BuildRepeated`, `BuildJudged`, `BaseBranchBroken`, `DiagnosisPrepared` and `DiagnosisPosted`.
