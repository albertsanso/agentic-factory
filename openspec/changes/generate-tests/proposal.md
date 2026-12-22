# Proposal

## Why

Raising the test coverage of a module (UC-07) is a low-risk use case that should earn trust early. Today it can only be asked for as an ordinary intent, which may also change product code.

## What Changes

- Propose pull requests that only add tests, and report the gain in coverage.
- Report the defects that new tests show, without repairing them.

## Capabilities

### New Capabilities

- `test-generation`: raising coverage with test-only changes

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-quality` (a check that only tests changed), workflow definitions, `config/agents/`.
- **Roadmap phase:** 2
- **Depends on:** `assist-on-pull-requests` (workflows per kind of work), `deliver-pull-requests`, `add-review-agents`

## Open Questions

- How does the factory know which files of a repository are test code?
- How does work end when a new test shows a defect? A stage that reports defects and has no rework blocks the work item today.
- What happens for a repository that does not define how its coverage is measured?
