# Proposal

## Why

Work starts only from an intent sent to the API. The low-risk use cases that should earn trust first are missing: reviewing people's pull requests (UC-04), explaining failed builds (UC-03) and raising test coverage (UC-07).

## What Changes

- Review pull requests written by people.
- Diagnose failed builds.
- Propose pull requests that only add tests.

## Capabilities

### New Capabilities

- `pull-request-review`: reviewing pull requests written by people
- `build-triage`: explaining and repairing failed builds
- `test-generation`: raising coverage with test-only changes

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-change-delivery` webhooks, workflow definitions, `config/agents/`.
- **Roadmap phase:** 2
- **Depends on:** `deliver-pull-requests`, `follow-pull-requests`, `add-review-agents`
