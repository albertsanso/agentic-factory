# asf-governance-api

Contracts of the budget check, the risk assessment and the gates.

## Contents

- `BudgetGuard`: for the LLM gateway, asked before each model call
- `GateApi`: for the orchestrator; assesses the change after a stage (`Assessment`: the tier, and the roles that the policy and the project require at it), opens a gate and withdraws those of a work item
- `GateRecords`, `GateRecord`: for change delivery; the assessment and the decided gates of a work item, with who decided and about what (`Subject`); `aboutTheChange()` leaves out those about a specification, which approve no change
- `GateRecords.returned`: which of many work items had a request for changes at a gate about the change
- `RecordedRisks`: the tier and required roles of the latest assessment of many work items, for the comparison of a draft of a workflow
- `WorkHistory`: which work items ended in a period, how given ones ended, how many rework rounds they had, and when each of many was blocked the last time; for the figures and the overview of work management
- `RiskTiers`: the latest tier of many work items, for their list
- `ActivePolicy` with `PolicyDemands`: for setting up projects; the approvals and risk classes of the active version, and which versions define classes
- `GateDecisions`: gates for a context that lets people decide (channels); which of given users can decide one, and deciding, with access to the project checked
- `BudgetCheck`: the budgets that apply to a run and what was spent of them, and the model and effort of its agent version
- `BudgetChanged`: a person set the budgets, with both amounts and their name
- `PolicyActivated`: a policy version became the active one, with the one before and who did it; without one before it was the system, at the first start. Only the audit journal takes it
- `BudgetExceeded`, `BudgetScope`: the event, once per run whose budget is used up
- `GateRequested`, `GateDecided`: the events of a gate; the orchestrator subscribes to the second

## Automatic merging

`AutomaticMerges` (`MergeDecision` with its `MergeReason`s, and the stop), `MergeSamples` (`MergeReview`), and the events `AutomaticMergingStopped`, `AutomaticMergingResumed`, `MergeDrawn` and `MergeReviewed`.

## Rules

- The answers of `WorkHistory` come from the journal and reach back as far as it does. A work item without an entry is missing, never guessed.
- `GateDecided` says when its gate opened; null in an event of an older release.
- A budget is used up when its cost has reached it.
- `open` is idempotent for its gate ID, which the caller chooses.
- Events are matched by their simple class names, so renaming one strands pending ones.
- `BudgetExceeded` is stored in the outbox by its simple class name. Channels subscribes to it, to tell the operators.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-governance-client`, `asf-governance-persistence`, `asf-governance-rest-api`, `asf-governance-adapter-api`, `asf-llm-gateway-core`, `asf-orchestrator-dbos`, `asf-project-workflow-core`, `asf-project-workflow-rest-api`, `asf-change-delivery-core`, `asf-work-management-core`, `asf-channels-core`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
