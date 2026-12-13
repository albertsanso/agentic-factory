# Proposal

## Why

Maven and the Enforcer keep modules apart, but nothing checks the rules inside a module. The structure proposal plans ArchUnit rules and shared fixtures in `asf-platform-test`, which does not exist.

## What Changes

- Add `asf-platform-test` with shared ArchUnit rules and test fixtures.
- Apply the rules in every module, and remove duplicated test setup such as the PostgreSQL and Git repository fixtures.

## Capabilities

### New Capabilities

None. This change sets `skip_specs: true`.

### Modified Capabilities

None.

## Impact

- **Affected:** Tests and build only; no change in behaviour.
- **Roadmap phase:** 1
- **Depends on:** nothing
