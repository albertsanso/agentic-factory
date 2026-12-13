# asf-e2e-tests

End-to-end tests that run the five packaged processes with real sandboxes.

## Contents

- `Factory`: starts, kills and restarts each process, with PostgreSQL and a demo repository
- `DeliveryIT`: delivery, failures and recovery scenarios
- `FakeClaude`: fake Messages API that picks its answer from the task text

## Rules

- Never call the real Claude API from these tests.
- Profiles `recovery` and `smoke` let `RecoveryIT` and `SmokeIT` in; neither test exists yet.
- Each process logs to `target/<module>.log`.

## Dependencies

Depends on the five `-runtime` modules only to build their jars first.

## Tests

`./mvnw clean verify -pl asf-e2e-tests -am`; needs Docker or Podman.
