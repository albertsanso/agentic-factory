# Proposal

## Why

The factory runs one control plane. While it restarts or its machine is down, no work moves, and a tool call that fails meanwhile can cost a run one of its attempts. Two things stand in the way of several replicas:

- DBOS recovers only the workflows of a replica's own executor ID, when that replica starts again. Nobody finishes the workflows of one that does not come back.
- `OutboxRelay` marks an event as delivered even if its process has no subscription for it. During an upgrade with replicas, one of the old release could take an event that only the new release knows, and it would be lost without a trace.

## What Changes

- Run several control plane replicas side by side.
- Let any replica finish the workflows that a lost one left open.
- Give up a workflow that no replica can finish, and show it to operators with the failed transitions.
- Never count an event as delivered by a release that does not know it.
- Let the gateways ask again when a control plane is lost while it answers, so that a tool call does not cost a run its attempt.
- Let one replica at a time poll GitHub, and let replicas start at the same moment.
- Offer several control planes in the Compose deployment, behind a proxy. One stays the default.

## Capabilities

### New Capabilities

- `control-plane-replication`: running several control planes and losing one of them

### Modified Capabilities

- `event-delivery`: an event that a process does not know is left for one that does
- `factory-deployment`: several control planes on the host, and their upgrade

## Impact

- **Affected:** `asf-platform-messaging` (`OutboxRelay`, a lease and a start lock in the schema `platform`), `asf-orchestrator-dbos` (takeover, `FailedTransitions`), `asf-control-plane-runtime` (`PlatformConfiguration`, `WorkflowConfiguration`, `PullRequestPoller`, the executor ID), both gateways, `deploy/`, `asf-e2e-tests`.
- **New dependency:** the image of HAProxy, only in a deployment with several control planes.
- **Not included:** two releases side by side as a way to upgrade, a replicated database, and more than one LLM gateway or execution process.
- **Roadmap phase:** 2
- **Depends on:** `package-deployment`. Most useful on several machines, so related to `run-sandboxes-on-kubernetes`.
