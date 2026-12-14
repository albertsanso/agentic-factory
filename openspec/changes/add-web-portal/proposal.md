# Proposal

## Why

The only interface is REST, and agents' reports have to be read from the database with SQL.

## What Changes

- Show work items, reports, changes and cost in a web portal, as in screens 05 and 07 of the [mockups](../../../docs/requirements/portal-screens.md).
- Let people submit intents, answer questions and decide at gates there.
- Sign people in with an identity provider, and choose one. `authenticate-services` leaves both to this change: until then, API users have tokens from a configuration file.
- Provide the navigation and conventions that all later screens share. Each of those belongs to the change that delivers its content.

## Capabilities

### New Capabilities

- `web-portal`: web interface for requesters, reviewers and operators

### Modified Capabilities

None.

## Impact

- **Affected:** A separate client with its own toolchain; `*-rest-api` need endpoints for reports. An IDE plugin is out of scope.
- **Roadmap phase:** 3
- **Depends on:** `authenticate-services`, `add-risk-gates`, `resume-blocked-work-items`, `meter-model-usage`

## Open Questions

- Which toolchain? The structure document only says that the portal is a separate client.
