# Proposal

## Why

The factory runs one control plane. While it restarts or its machine is down, no work moves, and a tool call that fails meanwhile can cost a run one of its attempts. Two things stand in the way of several replicas:

- DBOS recovers only the workflows of a replica's own executor ID, when that replica starts again. Nobody finishes the workflows of one that does not come back.
- `OutboxRelay` marks an event as delivered even if its process has no subscription for it. During an upgrade with replicas, one of the old release could take an event that only the new release knows, and it would be lost without a trace.

## What Changes

- Run several control plane replicas side by side.
- Let any replica finish the workflows that a lost one left open.
- Never count an event as delivered by a release that does not know it.

## Capabilities

### New Capabilities

- `control-plane-replication`: running several control planes and losing one of them

### Modified Capabilities

- `event-delivery`: an event that a process does not know is left for one that does

## Impact

- **Affected:** `OutboxRelay`, `asf-orchestrator-dbos`, `PlatformConfiguration`, `PullRequestPoller` (each replica polls by itself, which multiplies the requests to GitHub), the deployment.
- **Roadmap phase:** 2
- **Depends on:** `package-deployment`. Most useful on several machines, so related to `isolate-sandboxes-with-microvms`.

## Notes for the design

- The public `DBOS.resumeWorkflow` puts an open workflow back on a queue that every replica of the same `dbos.application.version` takes from. A transition normally takes less than a second, so one that has been open for minutes is abandoned, and a periodic sweep may be enough, without the paid Conductor.
- Many events have no subscription on purpose, such as `ToolInvoked`, so the relay must tell these from events that it does not know.
- Workflows of an older `dbos.application.version` can be finished only by a replica of that release.
