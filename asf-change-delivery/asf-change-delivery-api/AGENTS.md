# asf-change-delivery-api

Contracts of the delivery of a change as a pull request.

## Contents

- `ChangeDeliveryApi`: `delivers(repository)` (whether a repository has pull requests), `withdraw(workItem)` and `find(workItem)`
- `PullRequestView`, `DeliveryStatus`: what the HTTP answer and the callers see (`REQUESTED`, `OPEN`, `FAILED`, `WITHDRAWN`, `EMPTY`)
- `PullRequestOpened`, `DeliveryFailed`: the events that the orchestrator subscribes to

## Rules

- Events are matched by their simple class names, so renaming one strands pending ones.
- `PullRequestOpened` has no number or url when the change was empty: the work item is done without a pull request.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: the other submodules of this context, `asf-orchestrator-dbos`, `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `PullRequestIT` (`asf-e2e-tests`).
