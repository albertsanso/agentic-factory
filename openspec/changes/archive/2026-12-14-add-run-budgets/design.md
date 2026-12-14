# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- The LLM gateway is the only process through which every model call passes. It knows the run of a call, but not its work item, and has no database.
- The cost of each call is stored by `asf-agent-execution`, which knows the work item of a run. It arrives there in the background, a moment after the answer or much later after an outage.
- The calls of a run follow each other, and a work item has one run at a time. So at most one call per budget is open.
- The worker processes untrusted content, so it cannot be what enforces a limit.
- A `LlmException` that cannot be retried already ends the run as failed with its message, and a failed run already blocks the work item with "Stage '...' failed: " and that message. `HttpLlmClient` treats every status except 503 as such an exception.
- The target structure places budgets in `asf-governance`, which does not exist yet. `BudgetExceeded` is an event of its `api`.
- The one real run so far that was priced with `config/model-prices.yaml` cost $0.19 for a very small task (`docs/verification.md`).

## Goals / Non-Goals

**Goals:**

- One place decides that a budget is used up: the control plane.
- No second copy of the cost that could differ from the usage report.
- No new step in the workflow.

**Non-Goals:**

- Guaranteeing that a budget is never exceeded. See "A call is checked, not reserved".
- The other parts of governance: gates, policies, risk and audit. The new modules hold only budgets.

## Decisions

### Governance owns the limits, agent execution the cost

New modules `asf-governance-api`, `-core`, `-persistence`, `-rest-api` and `-client`, in the control plane. An `-adapter-api` is left out, as no context in the same process calls governance.

The aggregate `Budget` belongs to one work item and has two amounts: for the work item and for each of its runs. It stores no cost. `asf-governance-core` asks agent execution through a new interface in its `api`, `RunCosts`: the work item, cost of the run and cost of the work item for a run ID, and the cost for a work item ID. `RunCostsAdapter` in `asf-agent-execution-adapter-api` answers with the new `FindRunCostQuery` and `FindWorkItemCostQuery`, which add up the stored usage in SQL.

Alternatives:

- **Governance consumes `ModelUsageRecorded` and keeps a running total**, as the target structure says. Events arrive up to half a second late and in no fixed order, so a check right after a short tool call would miss the latest cost. The total is also a copy that can differ from the usage report. The event stays, for consumers that can be late.
- **Budgets inside `asf-agent-execution`.** Five modules fewer. But `set-up-projects`, `add-risk-gates` and `manage-policies-as-code` build on governance, and budgets would have to move with their data later.
- **Limits in the work item.** Work management has nothing to do with cost, and the gateway would need a second context for each check.

### The budget is stored at the first check

`POST /runs/{id}/budget-checks`, the interface `BudgetGuard` in `asf-governance-api`, answers with amount and cost for the run and for the work item, or 404 for an unknown run. It is a command, `CheckBudgetCommand`: the first check of a work item stores its `Budget` with the defaults of that moment, so a later change of the defaults does not affect running work. If a person has set the budget before, it is kept.

The defaults are `ASF_WORK_ITEM_BUDGET_USD` (40) and `ASF_RUN_BUDGET_USD` (6) of the control plane, which does not start if one is not above zero. The figures come from the mockups, which show €40 and €6. Compared with $0.19 for a very small task they leave much room; they are meant to stop loops, not normal work. The project owner can change them without a release.

Alternative: **create the budget when `IntentReceived` arrives.** The event can come after the first model call, so the check would need the same fallback anyway.

### Recording that a budget is used up

When a check finds that the cost has reached an amount, `Budget` records `BudgetExceeded(workItemId, runId, scope, budgetUsd, costUsd)` and the ID of the run, in one transaction with the row locked. A second check of the same run finds its ID and records nothing. If both budgets are used up, the event names the work item, because a retry alone does not help then.

Nothing subscribes to the event yet; `add-chat-notifications` will. The work item is blocked by the failed run, not by the event. A subscription that blocks it would compete with the result of the run.

### The gateway asks before each call and remembers the answer

`CompleteConversationCommandHandler` first asks `RunAllowance`, a new class in `asf-llm-gateway-core`. It keeps per run what was left at the last answer (the smaller of the two amounts) and the cost of the calls since:

1. If all usage of the run is delivered, it asks the control plane, with a timeout of 5 seconds. The answer replaces what it remembered. Nothing left: the call is refused for good.
2. If usage is still waiting, or the control plane cannot be reached, it uses what it remembers. Something left: the call goes on. Nothing left, or nothing remembered: the call fails as one that can be retried.

So cost is never missed and never counted twice, and the gateway alone never declares a budget used up; its worker asks again until the control plane decides. If the outage outlasts the retries of the worker, the attempt is lost, as when Claude is down.

`UsageRecorder.record` returns the cost it computed, and the recorder can tell whether usage of a run still waits. The memory holds the 10,000 runs used last, which is far more than can be active.

Alternatives:

- **Refuse every call that cannot be checked.** Simpler, but each restart of the control plane would stop all agents, which the metering requirement rules out today.
- **Allow every call that cannot be checked.** Then an outage removes the limit.
- **Return the rest of the budget with each usage report, without a check.** Saves a request per call, but a raised budget would not be noticed, and the first call of a run would be unchecked. One request in the same network is small compared with a model call.

### A refused call answers 402

The gateway answers 402 with the reason as problem detail, for example "The budget of this run is used up: $6.12 of $6.00 spent". The worker ends the run as failed with it, and the work item is blocked. `asf-llm-gateway-client` and the worker stay as they are. An unknown run also gets an answer that is not retried. A call that cannot be checked answers 503, like an overloaded model.

### A call is checked, not reserved

A call is allowed as long as anything is left, so a budget can be exceeded by the cost of one call. With the default model and 64,000 output tokens that is at most $1.28 for output, plus the input.

Alternative: **reserve the highest possible cost of a call, as `MeteredClaude` does in the smoke test.** The budget would hold exactly, but agents would be stopped with more than a dollar left, a fifth of the budget of a run, and often needlessly, as most answers are short.

### Reading and changing the budget

`GET /work-items/{id}/budget` answers with `workItemBudgetUsd`, `runBudgetUsd`, `costUsd`, `costComplete` and `leftUsd`, which is never negative. Before the first check it shows the defaults. `PUT` on the same path sets both amounts, which are required and above zero, else 400. Both answer 404 for an unknown work item, which governance asks `WorkItemApi`.

An own budget for a new intent is set with the `PUT` right after `POST /intents`; it applies from the next model call on. `POST /intents` stays as it is.

The handlers of governance use `RunCosts` and `WorkItemApi`, whose adapters need the buses that the handlers are registered in. `BusConfiguration` takes both interfaces lazily, so that Spring can create the buses first.

## Risks / Trade-offs

- [A run that is stopped loses its unfinished work, which was paid for] → The default is far above the cost seen so far, and a person can raise the budget while the agent works. Keeping the work of failed runs is a change of its own.
- [A retry gives the run a new budget, so a person can spend the rest of the work item's budget run by run] → Intended: a person decides each time, and the budget of the work item is the limit.
- [Calls of a model without a price are free for the budget] → Logged as a warning, `costComplete` shows it, and the limit of 100 calls per run stays. The requested model always has a price.
- [The gateway crashes before it reported a call, and the cost is missing] → As for the usage report; at most the calls that were waiting.
- [More than one gateway: each remembers only its own calls during an outage] → Today there is one. With several, the excess is limited to one outage.
- [Anyone who reaches the control plane can raise a budget] → As for all its interfaces, until `authenticate-services`.
- [Adding up the usage at each check] → At most 100 calls per run and a few runs per work item, found by existing indexes.
- [The blocked reason becomes part of the instructions if a person answers instead of retrying] → Harmless; the README recommends raising the budget and retrying.

## Migration Plan

- The new schema `governance` gets `V1` with the table `budget`. No existing table changes.
- Work items from before the upgrade get the default budget at their next model call, and what they cost before counts. One that already cost more than the default is blocked until its budget is raised.
- `dbos.application.version` stays the same, as no workflow changes.
- Upgrade the control plane before the LLM gateway: an older control plane answers 404 to a check, and the gateway would refuse every call as that of an unknown run. An older gateway works with the new control plane, without budgets.
- Going back: the LLM gateway first, then the control plane. The old release ignores the new schema.
