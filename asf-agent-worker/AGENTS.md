# asf-agent-worker

The agent loop. Processes untrusted content, holds no state and no credentials, and pulls its work over HTTP.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-agent-worker-core](asf-agent-worker-core/AGENTS.md) | The agent loop and the handling of one claimed run. |
| [asf-agent-worker-adapter-mcp](asf-agent-worker-adapter-mcp/AGENTS.md) | MCP client of the tool gateway. |
| [asf-agent-worker-runtime](asf-agent-worker-runtime/AGENTS.md) | Spring Boot process; its web server answers health only. |

## How it fits together

Claim a run → open its tools → call the model and run tools until it answers `done`, `blocked` or `defects` → report the result.

A long conversation is summarised by the model on the way: the worker appends the summary and the prompt of the run again, and goes on in the same sandbox. It keeps and sends every turn.
