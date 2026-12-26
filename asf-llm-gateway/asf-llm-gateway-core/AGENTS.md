# asf-llm-gateway-core

Sends a request to the model of its run, holds runs to their budgets, prices usage and reports it.

## Contents

- Package `domain.model`: `Message`, `ModelAnswer`, `ModelPrice`, `ModelRequest`, `ModelRoute`, `OfferedTool`, `PriceList`, `RequestedTool`, `TokenUsage`, `ToolReply` (entities and value objects)
- `CompleteConversationCommand` and its handler: the way in; the handler asks `RunAllowance` first, sends the call to the model that it names and records the usage of answers, also of those that broke off; in the `application.<use case>` package
- `ModelRequest` (with the attempt), `ModelAnswer` (with the summary of the reasoning), `Message`, `OfferedTool`, `RequestedTool`, `ToolReply`, `TokenUsage`, `ModelFailure`: values it carries
- `Redactor` (with `RedactionRules`): replaces secrets, and the kinds of personal data that are switched on, in the system prompt, user messages and tool results with `[redacted:<kind>:<run tag>-<n>]`, and restores them in the arguments of calls of built-in tools; the handler uses it before the provider and after it
- `TranscriptContent`: builds what a call said as JSON (new turns after the last answer, system prompt only without an earlier answer, the answer with its summary of reasoning); replaced by a reason above 5 MB
- `RunAllowance`: asks `BudgetGuard` before each call and remembers what is left and the model and effort of the run, for when it cannot ask; `BudgetUsedUp` when nothing is
- `PriceList`: cost of a `TokenUsage`, not rounded
- `UsageRecorder`: logs and prices each call and reports it from its own thread until the ledger takes it
- `ModelProvider`: outbound port, one per vendor; in package `domain.port`
- `ModelRoute`: model, effort, output limit, and the size at which to summarise (`compactAtTokens`, null unless the call allows it)

## Rules

- Does not depend on `asf-llm-gateway-api`; the REST adapter translates. Keep `Message` as opaque and append-only as `Turn` there.
- A new handler must be registered in `LlmGatewayApplication`.
- The model and effort of a call are those of the agent version of its run, named by the budget check; only the output limit is gateway configuration. A run's version never changes, so the remembered route is never stale.
- A call gets a size for summarising only if it says `mayCompact` and `asf.llm.compact-at-tokens` is above 0. The answer is then possibly `COMPACTED` or `NOT_COMPACTED`. Conversations are always sent in full: redaction numbers placeholders over all turns, so dropping one would change what they stand for.
- The transcript of `COMPACTED` holds the redacted summary and `replacesTurnsBefore`, the position at which the caller appends it; `NOT_COMPACTED` has no text.
- Only the control plane declares a budget used up. While usage of a run waits or the control plane cannot be reached, a call goes on only within the remembered rest, and otherwise fails as one to try again.
- Recording usage never holds up or fails an answer. Calls wait in memory; a retry repeats the call ID.
- A log line has tokens and cost, never content.
- Redaction is a pure function of the conversation, the run and the configuration; nothing is stored. Scan units in order and never look back: the redacted form of a conversation must stay a prefix of that of every longer one, or Claude can reject it and the prompt cache is lost. Answers (`turn`) are never touched; only the parsed `toolCalls` get the real values, and not those of external tools (`ExternalToolName.isExternal`), whose arguments leave the factory; `text` keeps placeholders.
- A rule is a bounded pattern with a kind. Add one with values that must match and values that must not (`RedactionRulesTest`), and with the 60 KB hostile input test. A new rule changes the earlier turns of a run under way: deploy it when no run is active.
- A failing redactor sends nothing: `ModelFailure`, not retryable, naming only the exception class.
- The transcript copy of an answer is made by `Redactor.redactAnswer` (known values become their placeholder, new ones `[redacted:<kind>:answer]`, at any depth); the answer that the agent gets is not touched. If building content fails the call goes on and the content is reported as omitted with the class of the exception only. No log line holds content.
- Redactions (place and kind, never the value) go to the ledger with the usage, for the turns after the last answer.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-agent-execution-api`, `asf-governance-api`, `asf-tool-gateway-api`, `commons-core`
- Used by: `asf-llm-gateway-adapter-anthropic`, `asf-llm-gateway-rest-api`, `asf-llm-gateway-runtime`

## Tests

`./mvnw test -pl asf-llm-gateway/asf-llm-gateway-core -am` (`PriceListTest`, `RedactionRulesTest`, `RedactorTest`, `UsageRecorderTest`, `RunAllowanceTest`, `CompleteConversationCommandHandlerTest`).
