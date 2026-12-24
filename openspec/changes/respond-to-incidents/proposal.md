# Proposal

## Why

The factory stops before deployment. It does not check whether a change works in production, and it cannot help when an alert fires (UC-06).

## What Changes

- Check deployments against the telemetry.
- Analyse alerts and propose a rollback or hotfix.
- Run only actions from approved runbooks.
- Add the figure for escaped defects to the dashboard.

## Capabilities

### New Capabilities

- `deployment-verification`: checking changes after deployment
- `incident-response`: triage of production alerts

### Modified Capabilities

- `factory-reporting`: escaped defects, which `add-factory-dashboard` leaves out as nothing records them yet

## Impact

- **Affected:** SRE agent, incident workflow, observability adapters.
- **Roadmap phase:** 4
- **Depends on:** `deliver-pull-requests`, `connect-external-mcp-tools`, `add-chat-notifications`, `add-factory-dashboard`

## Open Questions

- What counts as an escaped defect: a rollback, a bug linked to a delivered work item, or both?
