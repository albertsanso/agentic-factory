# asf-work-management

Bounded context that owns intents, work items, their lifecycle and the tasks of their plans. Runs inside the control plane.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-work-management-api](asf-work-management-api/AGENTS.md) | What other projects may call and consume. |
| [asf-work-management-core](asf-work-management-core/AGENTS.md) | Domain model and use cases of work items. |
| [asf-work-management-adapter-api](asf-work-management-adapter-api/AGENTS.md) | Serves `WorkItemApi` and `TaskApi` in process, through the buses. |
| [asf-work-management-persistence](asf-work-management-persistence/AGENTS.md) | JPA implementation of `WorkItemRepository`. |
| [asf-work-management-rest-api](asf-work-management-rest-api/AGENTS.md) | Public HTTP entry point of the factory. |

## How it fits together

`POST /intents` creates the work item and records `IntentReceived` in one transaction. The orchestrator then moves it between stages through `WorkItemApi`. When the last stage and its gate have passed, a repository with pull requests makes it `DELIVERING` and `DeliveryRequested` starts `asf-change-delivery`; the result completes or blocks it. A person can answer, retry, pause, resume and cancel it over HTTP; what the orchestrator must then do reaches it as `StageRequested` or `WorkItemCancelled`.

In a stage with tasks, the work item waits for one pass through the stage, as for a run, and `TaskPlan` waits for the runs and merges of the tasks (`TaskApi`). `TasksFinished` or `TasksBlocked` ends the pass.

Planned but not present yet: classifier and Jira adapters.
