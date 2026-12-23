# asf-governance

Bounded context that keeps autonomous work within limits that people set. It owns budgets (what a work item and each of its runs may cost) and the risk assessment of changes. Runs inside the control plane.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-governance-api](asf-governance-api/AGENTS.md) | Contracts of the budget check and of `GateApi`, and `BudgetExceeded`. |
| [asf-governance-core](asf-governance-core/AGENTS.md) | The `Budget` aggregate, risk rules and their assessment, and the use cases. |
| [asf-governance-persistence](asf-governance-persistence/AGENTS.md) | JPA implementation of the repositories. |
| [asf-governance-rest-api](asf-governance-rest-api/AGENTS.md) | HTTP side: the check, budgets and risk. |
| [asf-governance-adapter-api](asf-governance-adapter-api/AGENTS.md) | Serves `GateApi` in process, through the buses. |
| [asf-governance-client](asf-governance-client/AGENTS.md) | HTTP implementation of `BudgetGuard`. |

## How it fits together

Before each model call the LLM gateway asks `BudgetGuard` for the run. Governance stores no cost: it asks agent execution (`RunCosts`) and compares it with the budgets it owns. A person shows and sets budgets over HTTP; governance asks `WorkItemApi` whether the work item exists.

After every stage that succeeds the orchestrator asks `GateApi` for the risk tier of the change. Governance reads the changes, reports and risk claims from agent execution (`StageResults`), judges them by the rules of `config/risk.yaml`, and keeps one assessment per run.

A gate is about a change or about a specification (`GateSubject`). Only the requester decides about a specification, and never about a change.

`GateRecords` gives change delivery the assessment and the decided gates of a work item, for the pull request. It also keeps the audit journal (`governance.audit_entry`): one entry per event, written in the transaction of the event by `AuditRecorder` of the control plane. Planned but not present yet: policies.

The evidence of a gate holds the findings of the latest verification of each stage (`VerificationRecords` of quality).
