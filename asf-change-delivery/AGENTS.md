# asf-change-delivery

Bounded context that takes an approved change out of the factory: it pushes it to a branch `asf/<work item id>` of the repository on GitHub and opens one pull request. Nothing merges. Runs inside the control plane; it is the only context that holds the credentials of the GitHub App.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-change-delivery-api](asf-change-delivery-api/AGENTS.md) | `ChangeDeliveryApi`, the view of a pull request and the events `PullRequestOpened` and `DeliveryFailed`. |
| [asf-change-delivery-core](asf-change-delivery-core/AGENTS.md) | The `ChangeSet` aggregate, the delivery use cases, the ports, and the description of a pull request. |
| [asf-change-delivery-persistence](asf-change-delivery-persistence/AGENTS.md) | JPA implementation of `ChangeSetRepository`, in the schema `change_delivery`. |
| [asf-change-delivery-rest-api](asf-change-delivery-rest-api/AGENTS.md) | `GET /work-items/{id}/pull-request`. |
| [asf-change-delivery-adapter-api](asf-change-delivery-adapter-api/AGENTS.md) | Serves `ChangeDeliveryApi` in process, through the buses. |
| [asf-change-delivery-adapter-github](asf-change-delivery-adapter-github/AGENTS.md) | The GitHub App, its REST calls and the Git push. |

## How it fits together

When the last stage and its gate have passed, the workflow asks `ChangeDeliveryApi.delivers(repository)`. If the repository has `github` in `config/repositories.yaml`, work management sets the work item to `DELIVERING` and records `DeliveryRequested`. The control plane handles that event outside any workflow, because a push is slow: `DeliverChangeCommand` collects the approved change (from agent execution, and the gate record from governance), checks it against the digest that was approved, pushes it and opens the pull request. It records `PullRequestOpened`, or `DeliveryFailed` when repeating cannot help; two short workflows then complete or block the work item. Cancel withdraws the change set: the pull request is closed and the branch removed.

One `ChangeSet` exists per work item, and delivery repeats safely: the commit is deterministic, the push is forced only to `refs/heads/asf/<id>`, and an open pull request for the branch is found before one is created. A transaction-level advisory lock per work item keeps simultaneous requests from pushing twice.

The installation token lives for one delivery, reaches Git only in environment variables, and is redacted from every message.
