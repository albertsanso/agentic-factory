# asf-governance-persistence

JPA implementation of `BudgetRepository`.

## Contents

- Package `budget`: `BudgetRepositoryJpa`, `BudgetJPA`, its mappers and Spring Data helper

## Rules

- Owns the `governance` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- `update` locks the row before it loads the budget, so that two checks of a run record one event.
- Events are appended in the same transaction as the state change.

## Dependencies

- Uses: `asf-governance-api`, `asf-governance-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
