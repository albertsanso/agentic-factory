# Proposal

## Why

The workflow `simple@1.0.0` is hard-coded in `OrchestratorConfiguration`, so changing stages needs a release. Work items do not record which version they started with, so a changed workflow would also apply to running work.

## What Changes

- Read workflow definitions from `config/workflows/`.
- Validate and compile them at startup.
- Pin each work item to the version it started with.

## Capabilities

### New Capabilities

- `workflow-definitions`: declaring, validating and versioning workflows

### Modified Capabilities

None.

## Impact

- **Affected:** `OrchestratorConfiguration`, `CompiledWorkflow`, new `asf-project-workflow-core`, `WorkItem`.
- **Roadmap phase:** 1
- **Depends on:** nothing
