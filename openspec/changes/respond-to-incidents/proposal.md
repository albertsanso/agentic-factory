# Proposal

## Why

The factory stops before deployment. It does not check whether a change works in production, and it cannot help when an alert fires (UC-06).

## What Changes

- Check deployments against the telemetry.
- Analyse alerts and propose a rollback or hotfix.
- Run only actions from approved runbooks.

## Capabilities

### New Capabilities

- `deployment-verification`: checking changes after deployment
- `incident-response`: triage of production alerts

### Modified Capabilities

None.

## Impact

- **Affected:** SRE agent, incident workflow, observability adapters.
- **Roadmap phase:** 4
- **Depends on:** `deliver-pull-requests`, `connect-external-mcp-tools`, `add-chat-notifications`
