# asf-governance-rest-api

HTTP side of budgets.

## Contents

- `BudgetController`: `POST /runs/{id}/budget-checks`, `GET` and `PUT /work-items/{id}/budget`

## Rules

- Reaches the domain only by pushing commands and queries.
- An unknown run or work item answers 404, an amount that is missing or not above zero 400.
- Change the check together with `asf-governance-client`.

## Dependencies

- Uses: `asf-governance-api`, `asf-governance-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
