# asf-preview

Bounded context of temporary, running instances of a change, which people start from a work item that waits for approval or whose pull request is open. Runs inside the control plane.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-preview-api](asf-preview-api/AGENTS.md) | The events `PreviewStarted`, `PreviewVersionShown` and `PreviewEnded`. |
| [asf-preview-core](asf-preview-core/AGENTS.md) | The `Preview` aggregate, the choice of its version, starting, replacing and removing. |
| [asf-preview-persistence](asf-preview-persistence/AGENTS.md) | JPA implementation of `PreviewRepository`, in the schema `preview`. |
| [asf-preview-rest-api](asf-preview-rest-api/AGENTS.md) | `POST`, `GET` and `DELETE /work-items/{id}/preview`. |

## How it fits together

`StartPreviewCommand` only records a preview. `PreviewSweep` of the control plane claims what is due with a lease and pushes `AdvancePreviewCommand` on threads of its own: it looks at the work item and the time, removes sandboxes that are over, starts the newest generation, and checks the one that answers. Handlers of `PullRequestMerged`, `PullRequestClosed`, `WorkItemCancelled` and `WorkItemDone` only mark the preview; the sweep looks at the work item as well, so an event that arrives before the preview exists loses nothing.
