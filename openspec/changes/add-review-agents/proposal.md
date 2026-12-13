# Proposal

## Why

Only a Coder and a Tester exist. Nobody reviews readability, conventions or security, and nothing notices when an agent deletes or weakens a test to get a green build.

## What Changes

- Add a Reviewer and a Security agent with structured findings.
- Run SAST, secret, dependency and licence scans on the change.
- Detect weakened tests and new dependencies.
- Hold a stage until its exit criteria are met, such as a minimum coverage.

## Capabilities

### New Capabilities

- `change-verification`: review and security findings on a change

### Modified Capabilities

None.

## Impact

- **Affected:** `config/agents/`, `asf-quality` (finding), workflow definitions.
- **Roadmap phase:** 2
- **Depends on:** `loop-back-failed-verification`, `store-artifacts`
