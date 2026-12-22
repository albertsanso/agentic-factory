# Proposal

## Why

The factory reads the failed checks of its own pull requests only, and counts a flaky failure as a rework round. People get no help with failed builds of the main branch or of their own pull requests (UC-03).

## What Changes

- Diagnose failed builds.
- Tell flaky builds from broken ones.

## Capabilities

### New Capabilities

- `build-triage`: explaining failed builds

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-change-delivery`, workflow definitions, `config/agents/`.
- **Roadmap phase:** 2
- **Depends on:** `assist-on-pull-requests` (work that ends without a change), `follow-pull-requests`

## Open Questions

- Does this change also repair builds? The overview limits this phase to diagnosis, and the requirements cover only that.
- How is a flaky test recognised? A rerun on GitHub needs write access to Actions, which the App does not have; a rerun in the sandbox may not match the build.
- Which builds are watched, and where is the diagnosis of a failed main branch reported?
- Does a flaky failure of a pull request of the factory still count as a rework round? That would change `pull-request-follow-up`.
