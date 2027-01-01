# asf-change-delivery

Bounded context that takes an approved change out of the factory: it pushes it to a branch `asf/<work item id>` of the repository on GitHub and opens one pull request, then follows that pull request until it is merged or closed, and returns failed checks, requested changes and conflicts to the agents. It merges only where a project allows it and everything in the way of it is gone (see below). It also reviews pull requests that people wrote. Runs inside the control plane; it is the only context that holds the credentials of the GitHub App.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-change-delivery-api](asf-change-delivery-api/AGENTS.md) | `ChangeDeliveryApi` (also the authors of the commits that people pushed, and how the pull requests of many work items ended), the view of a pull request and the events `PullRequestOpened`, `DeliveryFailed`, `PullRequestFeedback`, `PullRequestMerged` and `PullRequestClosed`. |
| [asf-change-delivery-core](asf-change-delivery-core/AGENTS.md) | The `ChangeSet` aggregate, the delivery use cases, the ports, and the description of a pull request. |
| [asf-change-delivery-persistence](asf-change-delivery-persistence/AGENTS.md) | JPA implementation of `ChangeSetRepository`, in the schema `change_delivery`. |
| [asf-change-delivery-rest-api](asf-change-delivery-rest-api/AGENTS.md) | `GET /work-items/{id}/pull-request`. |
| [asf-change-delivery-adapter-api](asf-change-delivery-adapter-api/AGENTS.md) | Serves `ChangeDeliveryApi` in process, through the buses. |
| [asf-change-delivery-adapter-github](asf-change-delivery-adapter-github/AGENTS.md) | The GitHub App, its REST calls and the Git push. |

## How it fits together

A review of a person's pull request is a second aggregate, `PullRequestReview`, one per work item. Work management asks `reviewability` and records the review (`openReview`) in the transaction that creates the work item. `ReviewRequested` makes `ImportPullRequestCommand` fetch the head outside any workflow and store it as the starting change (`RunApi.importChange`) together with `PullRequestImported`, which starts the first stage. After the last stage the same `DeliveryRequested` makes `DeliverChangeCommandHandler` post the review instead of pushing (`ReviewPosting`): one `COMMENT` review, then `ReviewPosted` or `DeliveryFailed`.

When the last stage and its gate have passed, the workflow asks `ChangeDeliveryApi.delivers(repository)`. If the repository has `github` in `config/repositories.yaml`, work management sets the work item to `DELIVERING` and records `DeliveryRequested`. The control plane handles that event outside any workflow, because a push is slow: `DeliverChangeCommand` collects the approved change (from agent execution, and the gate record from governance), checks it against the digest that was approved, pushes it and opens the pull request. It records `PullRequestOpened`, or `DeliveryFailed` when repeating cannot help; two short workflows then complete or block the work item. Cancel withdraws the change set: the pull request is closed, and the branch removed unless people pushed to it.

One `ChangeSet` exists per work item, and delivery repeats safely: the commit is deterministic, the first push is forced only to `refs/heads/asf/<id>`, and later ones are never forced, and an open pull request for the branch is found before one is created. A transaction-level advisory lock per work item keeps simultaneous requests from pushing twice.

The installation token lives for one delivery, reaches Git only in environment variables, and is redacted from every message.

After the pull request opens, a scheduler of the control plane pushes `CheckPullRequestCommand` for each followed change set (`OPEN`, `REVISING`, or `FAILED` with a pull request). A check records, in this order, a merge (`MERGED`, and right after it whether people committed to the branch or altered the change in a merge commit), a closing (`CLOSED`) and, for an `OPEN` change set whose work item waits in review, the feedback that was not returned yet. Feedback imports the branch: its head `H` becomes the start of the next round through `RunApi.importChange`, in the same transaction as `PullRequestFeedback`, and the change set is `REVISING`. The next `DeliveryRequested` then adds a commit on top of `H` (`Workspace.update`), and the pull request is `OPEN` again.

Each check, in every followed status, also stores the head that it saw on the branch (`Follow.seenHead`, columns `seen_head` and `delivered_head` of migration `V6`). `ChangeDeliveryApi.branchHead` gives it and says whether it is the commit that the factory made of the delivered change (not a merge of what people pushed); `ChangeDeliveryApi.branchChange` imports that head, without a conflict merge and storing nothing, for previews.

The description of a pull request lists the open and accepted findings of the checks (`VerificationRecords` of quality).

## Merging without a person

Only `CheckPullRequestCommandHandler` calls `SourceHost.merge`. `MergeReadiness` judges what the platform says, `AutomaticMerges` of governance everything else, and the change set keeps the outlook, the grounds and whether the factory merged (`V15`). `config/repositories.yaml` can name `github.merge-method`, and a repository without named `checks` takes no part.

## Builds

It also judges failed builds and diagnoses broken ones. `BuildJudge` is the only judgement of a failed build, for followed pull requests, watched branches and requests alike: a `BuildFailure` per GitHub repository and commit, repeated once and only where the repository has `builds.rerun`. `WatchedBranch` follows one commit of a base branch (`CheckBranchCommand`). `BuildDiagnosis`, one per work item, is prepared outside any workflow (`PrepareDiagnosisCommand`, again at each poll while the build is repeated) and posted as one comment (`DiagnosisPosting`): a comment review or a commit comment, never anything that changes. The credential to run jobs again (`actions: write`) is asked for only for that call.
