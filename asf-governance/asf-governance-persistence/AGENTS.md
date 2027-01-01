# asf-governance-persistence

Implementation of `BudgetRepository`, `RiskAssessmentRepository` and `GateRepository` with JPA, and of `PolicyRepository` and `AuditEntryRepository` with JDBC.

## Contents

- Package `budget`: `BudgetRepositoryJpa`, `BudgetJPA`, its mappers and Spring Data helper
- Package `riskassessment`: `RiskAssessmentRepositoryJpa`, `RiskAssessmentJPA`, its mapper and helper; the risk is stored as JSON. The mapper also reads the rows of earlier releases, which hold the lines of the change in place of their number
- Package `gate`: `GateRepositoryJpa`, the rows of gates and of their decisions and helpers; the evidence is stored as JSON

- Package `auditentry`: `AuditEntryRepositoryJdbc`, the append-only journal (plain JDBC, `V4`)

- Package `policy`: `PolicyRepositoryJdbc`, the versions (as JSON, `PolicyContent`) and activations of policies (plain JDBC, `V6`)

- `V5` adds `gate.subject`, `CHANGE` for rows from before
- `V6` adds `policy_version` and `policy_activation`, and to `risk_assessment` the policy version and its roles, null for rows from before
- `V7` adds the risk classes of a policy version, with the examples for them, in a column of their own (`RiskClassContent`), and the class of an assessment; both are null without a class
- `V8` adds the index of the journal by type and time, for `workEnded`

- `V10` adds `automatic_merge_switch` (rows only added) and `merge_sample`; `automaticmergeswitch` and `mergesample` are plain JDBC, and a lock on the row of a sample decides who reviewed first

## Rules

- Owns the `governance` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- `update` locks the row before it loads the budget, so that two checks of a run record one event.
- Decisions are only ever inserted. Triggers in `V3` refuse updates, deletions and truncation of them, so never write one through JPA.
- `update` of a gate locks its row, so that two decisions take turns and `GateDecided` is recorded once.
- `governance.audit_entry` is only ever inserted: triggers in `V4` refuse updates, deletions and truncation. Never write it through JPA, and never add a delete (nothing deletes entries; a retention would need an exception in the trigger).
- `policy_version` and `policy_activation` are only ever inserted: triggers in `V6` refuse the rest. A published policy is read back and compared with its files, so a change of the types in `PolicyContent` must still read what is stored. Nothing about a class goes into `content`, which the previous release reads too.
- `mostRecent` loads its rows one at a time, as rows of earlier releases can hold megabytes of code.
- Events are appended in the same transaction as the state change.

## Dependencies

- Uses: `asf-governance-api`, `asf-governance-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

`GateRepositoryJpaTest`; `RiskAssessmentJPAToRiskAssessmentMapperTest`: the rows of every release, read with the JSON mapper of the application. `WorkFactsPersistenceTest` (`asf-control-plane-runtime`): the lookups of many work items. Also covered by `PolicyPublicationTest` and `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
