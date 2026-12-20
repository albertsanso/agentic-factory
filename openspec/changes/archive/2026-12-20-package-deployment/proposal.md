# Proposal

## Why

The processes are started by hand from jar files. There are no container images, no deployment descriptor and no tested way to upgrade. Replacing processes while agents work can cost runs their attempts: a worker that stops drops its runs, each of which starts its stage again, and a run has only three attempts.

## What Changes

- Build one container image per process.
- Describe a deployment on a single host with Compose, in which each process gets only the secrets and the network access that it needs.
- Let an agent worker that is stopped finish its runs first, for a limited time.
- Add an upgrade procedure, as a script, that replaces all processes without losing or repeating work.

Not in this change:

- Kubernetes, which comes with `isolate-sandboxes-with-microvms`.
- Several control planes, which come with `replicate-control-plane`.

## Capabilities

### New Capabilities

- `factory-deployment`: installing, scaling and upgrading the factory

### Modified Capabilities

None.

## Impact

- **Affected:** New `deploy/`; `WorkerPool` and the settings of `asf-agent-worker-runtime`; a new test in `asf-e2e-tests`; a CI workflow; `README.md` and the section on DBOS in `docs/requirements/project-structure-and-modules.md`.
- **Roadmap phase:** 1
- **Depends on:** `authenticate-services`, `add-observability`
