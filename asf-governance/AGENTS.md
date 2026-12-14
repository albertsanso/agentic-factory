# asf-governance

Bounded context that keeps autonomous work within limits that people set. So far it owns only budgets: what a work item and each of its runs may cost. Runs inside the control plane.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-governance-api](asf-governance-api/AGENTS.md) | Contract of the budget check, and `BudgetExceeded`. |
| [asf-governance-core](asf-governance-core/AGENTS.md) | The `Budget` aggregate and its use cases. |
| [asf-governance-persistence](asf-governance-persistence/AGENTS.md) | JPA implementation of the repository. |
| [asf-governance-rest-api](asf-governance-rest-api/AGENTS.md) | HTTP side: the check, and showing and setting budgets. |
| [asf-governance-client](asf-governance-client/AGENTS.md) | HTTP implementation of `BudgetGuard`. |

## How it fits together

Before each model call the LLM gateway asks `BudgetGuard` for the run. Governance stores no cost: it asks agent execution (`RunCosts`) and compares it with the budgets it owns. A person shows and sets budgets over HTTP; governance asks `WorkItemApi` whether the work item exists. There is no `-adapter-api`, as no context in the same process calls governance.

Planned but not present yet: gates, policies, risk and audit.
