# asf-operations-core

Domain model and use cases. Plain Java.

## Contents

- `DeploymentCheck` (`PENDING`, then decided once), `Comparison` (pure), `OpenCheck`, `EvaluateCheck`, `FindPendingChecks`, `FindChecks`, `FindRegression`; `Incident` with its `Alert`s (every text is data of a stranger) and `Analysis`, `ReceiveAlert`, by which a repository has one open incident for a fingerprint, `OpenRegressionIncident`, `PrepareIncident`, `PublishIncidentReport`, `FindIncidents`, `FindIncident`, `FindIncidentBrief`; ports `IncidentRepository`, `RepositoryNames` (all that are configured, which only the execution service knows), `DeploymentCheckRepository`, `Telemetry`, `TelemetryTargets`.

- Runbooks: `Runbook` (a version never changes; `counting` gives the highest approved one of each name), `RunbookAction`, `PublishRunbooks`, `ApproveRunbook` (approver role `security`), `FindRunbooks`, port `RunbookRepository`. No input of an action takes words of an agent or an alert.

## Rules

- What cannot be compared is `UNKNOWN`, never passed. No model judges a deployment. A new handler is registered in `BusConfiguration`.
- `ActionProposals` (which action is proposed and its gate), `Proposal`, `PublishIncidentReport` (proposes, and after the approval records `ActionRequested`), `ProposeRollback` (a blocked work item after a regression). Each runs in one transaction under the lock of the repository.
- `StartAction` (starting is stored before the platform is asked, and never repeated) with the port `ProductionWorkflows`, `CheckRecovery` under the sweep of checks, `FindActionOutcome`.
- `OnCall` (who may act on an incident; `IncidentDetails.actions` says so to the portal), `CloseIncident` (also ends its analysis and gate), `StartHotfix` (ordinary work in the name of the caller, with the report fenced).
