# asf-governance-client

HTTP implementation of `BudgetGuard`, used by the LLM gateway.

## Contents

- `HttpBudgetGuard`

## Rules

- Transport only. 404 means that there is no such run; any other error is an exception.

## Dependencies

- Uses: `asf-governance-api`
- Used by: `asf-llm-gateway-runtime`, `asf-control-plane-runtime` (test)

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
