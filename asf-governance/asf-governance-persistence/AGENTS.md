# asf-governance-persistence

JPA implementation of `BudgetRepository`, `RiskAssessmentRepository` and `GateRepository`.

## Contents

- Package `budget`: `BudgetRepositoryJpa`, `BudgetJPA`, its mappers and Spring Data helper
- Package `riskassessment`: `RiskAssessmentRepositoryJpa`, `RiskAssessmentJPA`, its mapper and helper; the risk is stored as JSON
- Package `gate`: `GateRepositoryJpa`, the rows of gates and of their decisions and helpers; the evidence is stored as JSON

- Package `auditentry`: `AuditEntryRepositoryJdbc`, the append-only journal (plain JDBC, `V4`)

- `V5` adds `gate.subject`, `CHANGE` for rows from before

## Rules

- Owns the `governance` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- `update` locks the row before it loads the budget, so that two checks of a run record one event.
- Decisions are only ever inserted. Triggers in `V3` refuse updates, deletions and truncation of them, so never write one through JPA.
- `update` of a gate locks its row, so that two decisions take turns and `GateDecided` is recorded once.
- `governance.audit_entry` is only ever inserted: triggers in `V4` refuse updates, deletions and truncation. Never write it through JPA, and never add a delete (nothing deletes entries; a retention would need an exception in the trigger).
- Events are appended in the same transaction as the state change.

## Dependencies

- Uses: `asf-governance-api`, `asf-governance-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
