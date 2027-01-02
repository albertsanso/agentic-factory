# asf-governance

Bounded context that keeps autonomous work within limits that people set. It owns budgets (what a work item and each of its runs may cost), the policy about changes with its versions, the risk assessment of changes, gates and the audit journal. Runs inside the control plane.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-governance-api](asf-governance-api/AGENTS.md) | Contracts of the budget check and of `GateApi`, and `BudgetExceeded`. |
| [asf-governance-core](asf-governance-core/AGENTS.md) | The `Budget`, `Gate` and `PolicyActivation` aggregates, policies and the assessment by them, and the use cases. |
| [asf-governance-persistence](asf-governance-persistence/AGENTS.md) | JPA implementation of the repositories. |
| [asf-governance-rest-api](asf-governance-rest-api/AGENTS.md) | HTTP side: the check, budgets, risk, policies, gates and the audit trail. |
| [asf-governance-adapter-api](asf-governance-adapter-api/AGENTS.md) | Serves `GateApi`, `ActivePolicy`, `GateRecords`, `RiskTiers` and `WorkHistory` in process, through the buses. |
| [asf-governance-client](asf-governance-client/AGENTS.md) | HTTP implementation of `BudgetGuard`. |

## How it fits together

Before each model call the LLM gateway asks `BudgetGuard` for the run. Governance stores no cost: it asks agent execution (`RunCosts`) and compares it with the budgets it owns. A person shows and sets budgets over HTTP; governance asks `WorkItemApi` whether the work item exists.

After every stage that succeeds the orchestrator asks `GateApi` for the risk tier of the change and the roles that must approve it at least. Governance reads the changes, reports and risk claims from agent execution (`StageResults`), judges them by the active version of the policy, and keeps one assessment per run, with that version and those roles. The [project](../asf-project-workflow/AGENTS.md) of the work item adds what its risk class and it itself ask for.

Policy versions come from `config/policies`, which the control plane publishes at startup. A person with the approver role `security` compares a version with the active one, on its examples and on past assessments, and activates it.

Channels lets people decide in chat through `GateDecisions`, which asks the same rules and checks access to the project.

A gate is about a change, a specification or an action on production (`GateSubject`). Only the requester decides about a specification, and never about a change. A gate about an action is opened by operations (`GateApi.openAction`) for the role `on-call`, is always of the highest tier, and its digest is that of the action with its inputs.

`GateRecords` gives change delivery the assessment and the decided gates of a work item, for the pull request. It also keeps the audit journal (`governance.audit_entry`): one entry per event, written in the transaction of the event by `AuditRecorder` of the control plane.

`WorkHistory` tells work management when work items ended and were blocked, from the journal, and `GateRecords.returned` which of many had their change returned at a gate: both for the figures and the overview of work.

The evidence of a gate holds the findings of the latest verification of each stage (`VerificationRecords` of quality).

Governance also says whether the factory may merge a change without a person (`AutomaticMerges`, asked by change delivery right before it merges), keeps the switch that stops all automatic merging, and draws and takes the reviews of what merged that way (`MergeSamples`).

The provenance names the issue that asked for the work, the account that set the label and when. `GateDecisions.openGate` gives the gate of a work item that waits.
