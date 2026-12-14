# asf-governance-api

Contract of the budget check.

## Contents

- `BudgetGuard`: for the LLM gateway, asked before each model call
- `BudgetCheck`: the budgets that apply to a run and what was spent of them
- `BudgetExceeded`, `BudgetScope`: the event, once per run whose budget is used up

## Rules

- A budget is used up when its cost has reached it.
- `BudgetExceeded` is stored in the outbox by its simple class name. Nothing subscribes to it yet.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-governance-client`, `asf-governance-persistence`, `asf-governance-rest-api`, `asf-llm-gateway-core`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
