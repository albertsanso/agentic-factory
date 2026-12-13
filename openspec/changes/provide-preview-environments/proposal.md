# Proposal

## Why

A change is checked only inside its sandbox. No one can look at the running result, and end-to-end or visual tests are not possible.

## What Changes

- Deploy a change to a temporary environment.
- Run end-to-end tests against it.

## Capabilities

### New Capabilities

- `preview-environments`: temporary deployments of a change

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-execution-core` (preview), `asf-execution-adapter-kubernetes`.
- **Roadmap phase:** 2
- **Depends on:** `deliver-pull-requests`, `isolate-sandboxes-with-microvms`
