# asf-operations-core

Domain model and use cases. Plain Java.

## Contents

- `DeploymentCheck` (`PENDING`, then decided once), `Comparison` (pure), `OpenCheck`, `EvaluateCheck`, `FindPendingChecks`, `FindChecks`, `FindRegression`; `Incident` with its `Alert`s (every text is data of a stranger) and `Analysis`, `ReceiveAlert`, by which a repository has one open incident for a fingerprint, `OpenRegressionIncident`, `PrepareIncident`, `PublishIncidentReport`, `FindIncidents`, `FindIncident`, `FindIncidentBrief`; ports `IncidentRepository`, `RepositoryNames` (all that are configured, which only the execution service knows), `DeploymentCheckRepository`, `Telemetry`, `TelemetryTargets`.

## Rules

- What cannot be compared is `UNKNOWN`, never passed. No model judges a deployment. A new handler is registered in `BusConfiguration`.
