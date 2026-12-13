# Proposal

## Why

Teams plan their work in an issue tracker, but the factory can only be reached over its own REST API.

## What Changes

- Create work items from labelled issues.
- Report progress, questions and results in the issue.

## Capabilities

### New Capabilities

- `issue-tracker-sync`: exchange with external issue trackers

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-work-management-adapter-jira`, webhooks.
- **Roadmap phase:** 3
- **Depends on:** `specify-intents`

## Open Questions

- Is Jira the first tracker, as the structure proposal assumes?
