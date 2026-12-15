# asf-e2e-tests

End-to-end tests that run the five packaged processes with real sandboxes.

## Contents

- `Factory`: starts, kills and restarts each process, with PostgreSQL and a demo repository; it can run more than one agent worker. It creates keys, users and an approver for each role of the shipped gate with `scripts/identities.sh`, approves open gates for a test, and passes each process only its own private key (`ASF_SERVICE_KEY_FILE`): control plane, LLM gateway, tool gateway and agent worker need one, execution does not
- `DeliveryIT`: delivery, rework of defects, failures, cancelling, recovery, usage, budget and gate scenarios
- `WorkflowVersionsIT`: changes the workflow files and restarts the control plane while work runs: running work keeps its version, also without a gate that new work has, and new work gets the highest one
- `ContainmentIT`: the fake model obeys a poisoned file of the repository, which tries to reach the network and to find credentials, keys and API tokens, or exhausts processes, memory or disk space while a second work item is delivered, or arms Git's hooks and settings and links to files outside the sandbox
- `RecoveryIT`: kills processes and freezes workers at random while intents are delivered, then checks the invariants in the database, the patches and the sandboxes; what waits for approval is approved once the faults are over. A second scenario lets a frozen worker report on a run that has passed to another attempt, and a third restarts the control plane while a gate is open
- `SmokeRun`: one intent on the demo repository through the factory and `MeteredClaude`, with its report; it approves the gate after its checks
- `SmokeIT`: `SmokeRun` with the real Claude API; writes `target/smoke-report.json`
- `SmokeRehearsalIT`: `SmokeRun` with `FakeClaude`, also stopped by the limit
- `SignInCheck`: makes `SmokeIT` fail before anything starts when a free request shows no working credentials
- `DemoRepository`: the program that the smoke test lets the agents finish, from `src/test/resources/demo`, with a hidden test that runs in a sandbox
- `DemoRepositoryIT`: the hidden test fails on the original code and passes on the reference solution
- `FakeClaude`: fake Messages API that picks its answer from the task text
- `MeteredClaude`: proxy to the real API that counts what answers cost, refuses a request that could exceed a limit, and passes the renewal of a sign-in through

## Rules

- Never call the real Claude API from these tests; only `SmokeIT` may, through `MeteredClaude`.
- `MeteredClaude` never logs headers or bodies. Its prices and known models are constants, with the date they were checked.
- Profiles `recovery` and `smoke` let `RecoveryIT` and `SmokeIT` in. `-Dasf.recovery.intents` (100) and `-Dasf.recovery.seed` set the size of `RecoveryIT` and its sequence of faults; timing still differs between runs.
- Each process logs to `target/<module>.log`.

## Dependencies

Depends on the five `-runtime` modules only to build their jars first, and on `asf-execution-adapter-docker` for `DemoRepository`, and on the Anthropic SDK for `SignInCheck`, and on `asf-platform-security` to sign calls in the place of a process.

## Tests

`./mvnw clean verify -pl asf-e2e-tests -am`; needs Docker or Podman. `MeteredClaudeTest` and `SignInCheckTest` run against a local server and need neither.
