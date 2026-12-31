# asf-quality

Bounded context that decides whether a change meets the exit criteria of a stage. It owns the verifications, the findings that people accepted, and the evaluations of agent versions with their suites. Runs inside the control plane.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-quality-api](asf-quality-api/AGENTS.md) | `VerificationApi`, `VerificationRecords` and the events `StageVerified` and `FindingAccepted`. |
| [asf-quality-core](asf-quality-core/AGENTS.md) | The `Verification` aggregate, the checks and their use cases. |
| [asf-quality-persistence](asf-quality-persistence/AGENTS.md) | JDBC implementation of the repositories, schema `quality`. |
| [asf-quality-adapter-api](asf-quality-adapter-api/AGENTS.md) | Serves the `api` in process, through the buses. |
| [asf-quality-rest-api](asf-quality-rest-api/AGENTS.md) | HTTP side: verifications and accepted findings. |
| [asf-quality-scanner](asf-quality-scanner/AGENTS.md) | `asf-scan`, the program of the scanner image. |

## How it fits together

Work management searches repositories through `RepositorySearch`, for campaigns.

After a stage with `exit` criteria succeeded, the orchestrator asks `VerificationApi` and ends its workflow. `VerificationSweep` of the control plane claims the verification and runs it outside any transaction; the result, its `check-report` artifact and `StageVerified` are stored in one. Later runs read the check report as a report of `factory-checks`.

An evaluation runs each task of the suites of a role against one version: a trial is a run without a work item, which quality requests through `RunApi.requestTrial` and hears about with `TrialEnded`. `EvaluationSweep` of the control plane starts trials, grades them outside any transaction and ends evaluations. Agent execution asks `AgentEvaluations` of `asf-quality-api` before it releases a version.

Quality uses the `api` of agent execution, execution, knowledge and work management. Governance, change delivery and agent execution use `asf-quality-api`; quality uses neither governance nor change delivery.
