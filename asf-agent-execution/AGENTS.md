# asf-agent-execution

Bounded context that owns runs: queueing, claiming with a lease, run tokens, results and the collected code changes. Runs inside the control plane.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-agent-execution-api](asf-agent-execution-api/AGENTS.md) | Contract of runs, one interface per kind of caller. |
| [asf-agent-execution-core](asf-agent-execution-core/AGENTS.md) | Run lifecycle: leases, attempts, tokens and collecting changes. |
| [asf-agent-execution-persistence](asf-agent-execution-persistence/AGENTS.md) | JDBC implementation of `RunRepository`; the run queue is a table. |
| [asf-agent-execution-rest-api](asf-agent-execution-rest-api/AGENTS.md) | HTTP side of the run interfaces, plus the patch download. |
| [asf-agent-execution-client](asf-agent-execution-client/AGENTS.md) | HTTP implementation of `RunQueue` and `RunAccess` for other processes. |

## How it fits together

The orchestrator requests a run (`RunApi`), a worker claims and finishes it (`RunQueue`), and the tool gateway resolves its token (`RunAccess`). `RunService` implements all three.

Planned but not present yet: agent registry.
