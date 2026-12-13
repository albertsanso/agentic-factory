# asf-e2e-tests

End-to-end tests that run the five packaged processes with real sandboxes.

## Contents

- `Factory`: starts, kills and restarts each process, with PostgreSQL and a demo repository
- `DeliveryIT`: delivery, failures and recovery scenarios
- `SmokeRun`: one intent on the demo repository through the factory and `MeteredClaude`, with its report
- `SmokeIT`: `SmokeRun` with the real Claude API; writes `target/smoke-report.json`
- `SmokeRehearsalIT`: `SmokeRun` with `FakeClaude`, also stopped by the limit
- `DemoRepository`: the program that the smoke test lets the agents finish, from `src/test/resources/demo`, with a hidden test that runs in a sandbox
- `DemoRepositoryIT`: the hidden test fails on the original code and passes on the reference solution
- `FakeClaude`: fake Messages API that picks its answer from the task text
- `MeteredClaude`: proxy to the real API that counts what answers cost and refuses a request that could exceed a limit

## Rules

- Never call the real Claude API from these tests; only `SmokeIT` may, through `MeteredClaude`.
- `MeteredClaude` never logs headers or bodies. Its prices and known models are constants, with the date they were checked.
- Profiles `recovery` and `smoke` let `RecoveryIT` (not written yet) and `SmokeIT` in.
- Each process logs to `target/<module>.log`.

## Dependencies

Depends on the five `-runtime` modules only to build their jars first, and on `asf-execution-adapter-docker` for `DemoRepository`.

## Tests

`./mvnw clean verify -pl asf-e2e-tests -am`; needs Docker or Podman. `MeteredClaudeTest` runs against a local server and needs neither.
