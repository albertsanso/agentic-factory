# asf-operations-core

Domain model and use cases. Plain Java.

## Contents

- `DeploymentCheck` (`PENDING`, then decided once), `Comparison` (pure), `OpenCheck`, `EvaluateCheck`, `FindPendingChecks`, `FindChecks`, `FindRegression`; ports `DeploymentCheckRepository`, `Telemetry`, `TelemetryTargets`.

## Rules

- What cannot be compared is `UNKNOWN`, never passed. No model judges a deployment. A new handler is registered in `BusConfiguration`.
