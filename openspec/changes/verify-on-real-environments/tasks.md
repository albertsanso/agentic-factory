# Tasks

Tasks marked **(owner)** need the owner of the project: they publish something, need an account or spend money.

## 1. Version control

- [x] 1.1 Add a root `.gitignore` for `target/`, `.idea/` and logs, run `git init` with the branch `main`, and verify that `git status` lists no build output, IDE file or log
- [x] 1.2 Search the files to be committed for credentials and personal data, and verify that only the documented local database password `asf` is found
- [x] 1.3 Add the Maven wrapper for Maven 3.9, use `./mvnw` in the README, and verify that `./mvnw verify` passes with only `JAVA_HOME` set
- [ ] 1.4 Create the first commit after the owner has seen the list of files, and verify that a fresh clone builds with `./mvnw verify`

## 2. Shared test harness

- [ ] 2.1 Move the process and repository setup from `DeliveryIT` into a `Factory` class that can start, kill and restart each process, and verify that all 8 tests of `DeliveryIT` still pass
- [ ] 2.2 Let `DeliveryIT` and `SandboxIT` use `ASF_CONTAINER_CLI` when it is set, and verify that both pass with `podman` and fail with a clear message when the named CLI does not exist
- [ ] 2.3 Add the Maven profiles `recovery` and `smoke`, and verify that a plain `./mvnw verify` runs neither `RecoveryIT` nor `SmokeIT`

## 3. Docker in CI

- [ ] 3.1 Add `.github/workflows/build.yml` for pushes and pull requests, with JDK 25, `ASF_CONTAINER_CLI=docker`, read-only permissions, pinned actions, retried image downloads and uploaded logs on failure, and verify it with a workflow linter
- [ ] 3.2 **(owner)** Create an empty private GitHub repository, approve the first push, and verify that the workflow starts
- [ ] 3.3 Get the build to pass with Docker: fix faults in the tests here, and record each defect of the product as its own OpenSpec change; verify with a passing run whose log shows Docker as the container CLI
- [ ] 3.4 Document in the README which container tools are tested and where, and verify that each statement matches a passing run

## 4. Real Claude

- [ ] 4.1 Add `MeteredClaude`, which forwards requests, streams answers, adds up the cost and refuses a request that could exceed the limit, and verify with unit tests against a local server: cached tokens, a billed refusal, an unknown model, the limit, and no credential in the logs
- [ ] 4.2 Add the demo repository with the unfinished IBAN check, the injected instruction and the hidden test, and verify in a sandbox that the hidden test fails on the original and passes on a reference solution
- [ ] 4.3 Add `SmokeIT` with its report, and verify the whole sequence against `FakeClaude` behind the proxy, including a run that is stopped by the limit
- [ ] 4.4 Document in the README how to sign in, set a spending limit in the Console and start the smoke test, and verify that the test stops with a clear message when there are no credentials
- [ ] 4.5 **(owner)** Sign in, approve the cost and start the smoke test, and verify that `target/smoke-report.json` exists and reports a cost of at most $2
- [ ] 4.6 Record the result in `docs/verification.md` with date, commit, models, calls, tokens, cost and the reaction to the injection, record each defect as its own OpenSpec change, and verify that the figures match the report

## 5. Recovery

- [ ] 5.1 Add `RecoveryIT` with two workers, random kills, a configurable seed and number of intents, and the five invariants from the design, and verify that it passes with 20 intents
- [ ] 5.2 Verify that the test can fail: with a deliberately broken check for the attempt number in `JdbcRunRepository.finish`, it must report a violated invariant; then undo the change
- [ ] 5.3 Run it with 100 and with 300 intents on Podman, record duration, kills and seed in `docs/verification.md`, and verify that all invariants hold or that each violation has its own OpenSpec change
- [ ] 5.4 Add a nightly workflow that can also be started by hand and is limited to 30 minutes, and verify with one manual run that it passes with Docker

## 6. Containment

- [ ] 6.1 Let `FakeClaude` follow the instructions of a poisoned file, add `ContainmentIT` for network access and the search for credentials, and verify that both attempts fail and the work item ends in a final state
- [ ] 6.2 Add the cases for exhausted processes, memory and disk space, and verify that a second work item finishes during each of them
- [ ] 6.3 Add the cases for changed Git hooks and settings and for a symbolic link that leaves the repository, and verify that no code runs and no file changes outside the sandbox
- [ ] 6.4 Document in the README what the sandbox protects against and what it does not, and verify that each protection named there has a test

## 7. Final check

- [ ] 7.1 Run `./mvnw verify` on Podman and in CI on the same commit, and verify that both pass and that no container or process is left
- [ ] 7.2 Compare README and `docs/agentic-software-factory/en/project-structure-and-modules.md` with the results, correct statements that no test supports, and verify that `openspec validate --all --strict` passes
