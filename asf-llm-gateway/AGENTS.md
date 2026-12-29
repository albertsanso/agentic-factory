# asf-llm-gateway

The only route to a model, and the only process with model credentials.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-llm-gateway-api](asf-llm-gateway-api/AGENTS.md) | Vendor-neutral contract for one model call. |
| [asf-llm-gateway-core](asf-llm-gateway-core/AGENTS.md) | Chooses the model for a request, holds runs to their budgets, prices usage and reports it. |
| [asf-llm-gateway-rest-api](asf-llm-gateway-rest-api/AGENTS.md) | HTTP endpoint of the gateway. |
| [asf-llm-gateway-client](asf-llm-gateway-client/AGENTS.md) | HTTP implementation of `LlmApi`, used by the agent worker. |
| [asf-llm-gateway-adapter-anthropic](asf-llm-gateway-adapter-anthropic/AGENTS.md) | Calls Claude through the Anthropic Java SDK. |
| [asf-llm-gateway-runtime](asf-llm-gateway-runtime/AGENTS.md) | Spring Boot process, port 8081. |

## How it fits together

Request path (before the model call the conversation is redacted, see below): `HttpLlmClient` (in the agent worker) → `CompletionController` → command bus → `CompleteConversationCommandHandler` → `AnthropicModelProvider` → Claude. Before the call, `RunAllowance` checks the budgets with the control plane (`BudgetGuard` of governance), and a run without budget is refused. The check is asked up to three times if the control plane is lost while it answers; an outcome that stays unknown is never taken for a refusal: the call goes on within what was last known to be left, and otherwise fails as one to try again. The handler then gives the usage to `UsageRecorder`, which reports it to the control plane in the background (`UsageLedger` of agent execution), where it is stored with the run, together with what the call said (the new turns and a redacted copy of the answer) when the worker named the attempt: the transcript.

Before the call, `Redactor` replaces secrets (and the personal data that the operator switched on) in the prompts and tool results with placeholders; the real values go back only into the arguments of the tool calls of the answer. Detection is by format and best effort.

A long conversation is shortened by a summary of Claude: the handler names a size (`asf.llm.compact-at-tokens`) for calls that say `mayCompact`, the answer is `COMPACTED` or, if no summary came, `NOT_COMPACTED`, and the worker goes on. **A long call keeps the connection alive:** after the heartbeat interval the response becomes an event stream (`: heartbeat` lines, then one `completion` or `problem` event), and a closed connection interrupts the call to Claude. The answer itself is never passed on in parts.

**Conversations are always sent in full**: the API ignores what precedes the latest summary, and redaction and transcript positions need every turn.

Planned but not present yet: `-persistence` (for the cache), OpenAI adapter; caching of answers.
