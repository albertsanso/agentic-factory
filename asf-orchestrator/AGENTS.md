# asf-orchestrator

Moves work items through workflow stages. Coordinates the contexts and owns none of their state (it has no database schema of its own).

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-orchestrator-core](asf-orchestrator-core/AGENTS.md) | Plain Java interpreter of a compiled workflow. |
| [asf-orchestrator-dbos](asf-orchestrator-dbos/AGENTS.md) | Durable workflows with DBOS, started by domain events. |
| [asf-orchestrator-rest-api](asf-orchestrator-rest-api/AGENTS.md) | HTTP to list and retry transitions whose workflow failed or was given up. |

## How it fits together

Decisions live in `core`, execution in `dbos`. A change of engine rewrites only `dbos`.

Any replica can finish the workflows of one that is lost: `AbandonedTransitions` in `dbos` takes them over and gives one up after five times. The control plane sweeps.

A stage with `tasks` requests the runs and merges of the tasks of a plan while there are open ones (`TaskApi` of work management decides which), and a single run afterwards.

A stage with exit criteria is followed by a verification (`VerificationApi` of quality); the workflow ends and `StageVerified` starts the next.

## Builds

A diagnosis is posted like a review (`Action.PostReview`). `DiagnosisPrepared` starts its stage and `DiagnosisPosted` completes it, with or without a run.
