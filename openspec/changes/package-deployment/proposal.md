# Proposal

## Why

The processes are started by hand from jar files. There are no container images, no deployment descriptors and no tested way to upgrade or to run replicas.

## What Changes

- Build one container image per process.
- Describe a deployment with several replicas.
- Make upgrades safe for running work.

## Capabilities

### New Capabilities

- `factory-deployment`: installing, scaling and upgrading the factory

### Modified Capabilities

None.

## Impact

- **Affected:** New `deploy/`; all runtime modules; DBOS executor IDs.
- **Roadmap phase:** 1
- **Depends on:** `authenticate-services`, `add-observability`

## Open Questions

- Kubernetes from the start, or Compose for phase 1?
