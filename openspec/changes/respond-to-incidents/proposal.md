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
- `release-management`: deployments are recorded also for work that is in no release
- `human-gates`: a gate about an action on production

## Impact

- **Affected:** new context `asf-operations`, agent `sre`, incident workflow, deployments of change delivery, gates, dashboard and portal.
- **Roadmap phase:** 4
- **Depends on:** `deliver-pull-requests`, `connect-external-mcp-tools`, `add-chat-notifications`, `add-factory-dashboard`

## Decisions

- An escaped defect is a delivered work item that a person names as the cause of a rollback or of a bug in production, counted once.
- Telemetry comes from a Prometheus-compatible server; agents read logs and traces through external tools.
- An action of a runbook starts a workflow of the repository; the factory deploys nothing itself.
- Not included: automatic rollback, faster gates for hotfixes, postmortem drafts.
