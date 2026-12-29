# asf-governance-client

HTTP implementation of `BudgetGuard`, used by the LLM gateway.

## Contents

- `HttpBudgetGuard`

## Rules

- Transport only. 404 means that there is no such run; any other error is an exception. The check only reads, so it is repeated (`RepeatedCall`) when the control plane was lost while it answered.

## Dependencies

- Uses: `asf-governance-api`, `asf-platform-security`
- Used by: `asf-llm-gateway-runtime`, `asf-control-plane-runtime` (test)

## Tests

No tests of its own. Covered by `BudgetCheckRepeatTest` (`asf-llm-gateway-runtime`), `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
