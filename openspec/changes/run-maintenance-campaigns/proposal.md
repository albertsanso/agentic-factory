# Proposal

## Why

Work covers one repository at a time. Fixing a vulnerability or updating a library everywhere (UC-05) means one intent per repository and no overview.

## What Changes

- Run one change across many repositories.
- Try it on a few first, limit what runs at the same time and track it to the end.

## Capabilities

### New Capabilities

- `maintenance-campaigns`: one change across many repositories

### Modified Capabilities

None.

## Impact

- **Affected:** Campaign workflow in `asf-orchestrator`, `asf-change-delivery`.
- **Roadmap phase:** 3
- **Depends on:** `deliver-pull-requests`, `set-up-projects`, `add-run-budgets`
