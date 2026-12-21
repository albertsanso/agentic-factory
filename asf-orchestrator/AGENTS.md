# asf-orchestrator

Moves work items through workflow stages. Coordinates the contexts and owns none of their state (it has no database schema of its own).

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-orchestrator-core](asf-orchestrator-core/AGENTS.md) | Plain Java interpreter of a compiled workflow. |
| [asf-orchestrator-dbos](asf-orchestrator-dbos/AGENTS.md) | Durable workflows with DBOS, started by domain events. |

## How it fits together

Decisions live in `core`, execution in `dbos`. A change of engine rewrites only `dbos`.

A stage with exit criteria is followed by a verification (`VerificationApi` of quality); the workflow ends and `StageVerified` starts the next.
