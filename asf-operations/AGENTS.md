# asf-operations

Bounded context of what runs in production. It checks each deployment to production of a repository with `telemetry` against the telemetry server. Runs inside the control plane.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-operations-api](asf-operations-api/AGENTS.md) | The event `DeploymentRegressed` and `DeploymentRegressions`, which channels asks. |
| [asf-operations-core](asf-operations-core/AGENTS.md) | The `DeploymentCheck` aggregate, `Comparison`, the use cases and the ports. |
| [asf-operations-persistence](asf-operations-persistence/AGENTS.md) | The schema `operations`. |
| [asf-operations-adapter-api](asf-operations-adapter-api/AGENTS.md) | Serves `DeploymentRegressions` in process. |
| [asf-operations-adapter-prometheus](asf-operations-adapter-prometheus/AGENTS.md) | The port `Telemetry` over the HTTP API of Prometheus. |
| [asf-operations-rest-api](asf-operations-rest-api/AGENTS.md) | `GET /deployment-checks`. |

## How it fits together

Change delivery records deployments and publishes `ProductionDeployed`; `OperationsConfiguration` of the control plane pushes `OpenCheckCommand`. `DeploymentCheckSweep`, under the lease `deployment-checks`, pushes `EvaluateCheckCommand` for each pending check. The settings are read by `TelemetryFile` of the control plane.
