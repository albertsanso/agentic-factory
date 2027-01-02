# asf-operations-api

Contracts of operations for other contexts.

## Contents

- `DeploymentRegressed`, `IncidentOpened`, `IncidentPrepared`, `IncidentReported` (published: keep their shapes and names), `DeploymentRegressions`, and `IncidentAnalyses`, which the orchestrator asks for what an analysis is told.

- `RunbookApproved`.

## Rules

- Depends on `asf-platform-kernel` only.
- `ActionRequested`, `ActionRefused`, `ActionNotStarted` and `ActionOutcomes`.
- `IncidentClosed`, `HotfixStarted`.
