# Tasks

## 1. Collecting changes

- [x] 1.1 Add unit tests for `SandboxService.changes` with a container runtime whose sandbox ends during collection, and verify that they fail against the current code
- [x] 1.2 Return no changes when the sandbox is gone after a failed collection, and verify that the unit tests pass and that a failure in a living sandbox is still reported
- [x] 1.3 Verify that `SandboxIT.endsByItselfAfterItsLifetime` passes 15 times in a row with real containers, and that `./mvnw verify` passes
