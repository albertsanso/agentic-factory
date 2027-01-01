# asf-work-management

Bounded context that owns intents, work items, their lifecycle and the tasks of their plans. Runs inside the control plane. It also owns the requirements of projects, their backlog and their iterations.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-work-management-api](asf-work-management-api/AGENTS.md) | What other projects may call and consume. |
| [asf-work-management-core](asf-work-management-core/AGENTS.md) | Domain model and use cases of work items. |
| [asf-work-management-adapter-api](asf-work-management-adapter-api/AGENTS.md) | Serves `WorkItemApi`, `TaskApi` and `IterationApi` in process, through the buses. |
| [asf-work-management-persistence](asf-work-management-persistence/AGENTS.md) | JPA implementation of `WorkItemRepository`; requirements, iterations and figures with JDBC. |
| [asf-work-management-rest-api](asf-work-management-rest-api/AGENTS.md) | Public HTTP entry point of the factory. |

## How it fits together

`POST /intents` creates the work item and records `IntentReceived` in one transaction. The orchestrator then moves it between stages through `WorkItemApi`. When the last stage and its gate have passed, a repository with pull requests makes it `DELIVERING` and `DeliveryRequested` starts `asf-change-delivery`; the result completes or blocks it. A person can answer, retry, pause, resume and cancel it over HTTP; what the orchestrator must then do reaches it as `StageRequested` or `WorkItemCancelled`.

In a stage with tasks, the work item waits for one pass through the stage, as for a run, and `TaskPlan` waits for the runs and merges of the tasks (`TaskApi`). `TasksFinished` or `TasksBlocked` ends the pass.

A requirement becomes work items through `RequirementWorkStarter`, which works out what is due whenever somebody starts something and whenever a work item is done. It is the only place that creates them, in continuous flow and in iterations alike.

This context also reports on the work of all projects that a person may see: the overview (open work by stage, blocked work, active iterations) and the figures of delivery (lead time, acceptance, cost), with the work items behind each. Both are computed on request from its own rows and one lookup each in governance, change delivery and agent execution; nothing is stored for them.

Planned but not present yet: the classifier adapter. Issues of a tracker are not an adapter of this context: [asf-issue-tracking](../asf-issue-tracking/AGENTS.md) is one of its own and reaches work management through `IntentIntake`.

## Campaigns

`Campaign` (with its `CampaignMember`s, one per configured repository) is in `domain.model`, `CampaignProgress` (pure), `CampaignStates`, `CampaignReader`, `BriefRule` and `ConfiguredRepositories` in the core root, the port `CampaignRepository` in `domain.port`, and `persistence.campaign` stores them (`V24`, `V25`). Every write runs in `CampaignRepository.locked`. The HTTP side is `CampaignController`; the control plane has `CampaignSweep` and `CampaignSearchSweep`. See [the root](../AGENTS.md#campaigns).

## Builds

A work item of the kind `DIAGNOSIS` diagnoses a failed build (`requestdiagnosis`: `POST /build-diagnoses`, or the watched branch with the requester `factory`). Blocked before its stage, a retry records `DiagnosisRequested` again.
