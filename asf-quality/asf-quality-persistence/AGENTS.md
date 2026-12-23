# asf-quality-persistence

Plain JDBC implementation of the repositories of `asf-quality-core`.

## Contents

- Package `verification`: `VerificationRepositoryJdbc`, which publishes `StageVerified` in the transaction of the change
- Package `sandboxremoval`: `SandboxRemovalsJdbc`, the sandboxes of checks that could not be removed (V3)
- Package `coveragebaseline`: `CoverageBaselinesJdbc`
- Package `evaluation`: `EvaluationRepositoryJdbc` (V5: suites and trials as one JSON column, changes lock the row; publishes `EvaluationRequested` and `EvaluationEnded`)
- Package `suiteversion`: `SuiteVersionsJdbc` (V4)
- Package `acceptedfinding`: `AcceptedFindingRepositoryJdbc`, which publishes `FindingAccepted` once

## Rules

- Owns the `quality` schema. Add a new `V<n>__*.sql`; never edit an applied migration. A claim uses `for update skip locked`.

## Tests

`./mvnw test -pl asf-quality/asf-quality-persistence -am` (`VerificationRepositoryJdbcTest`, against PostgreSQL).
