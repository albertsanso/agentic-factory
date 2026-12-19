# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- The LLM gateway holds the model credentials, has no database and calls no other process of the factory. The control plane is the only process that holds state.
- A request to the gateway names its run. The gateway does not know the role, stage or work item; the run in `asf-agent-execution` has all three.
- The worker processes untrusted content, so it cannot be the source of cost figures.
- With server-side fallback, `usage` covers only the attempt that answered. `usage.iterations` lists every attempt, and a plain entry may name no model; then it is the requested one.
- Claude bills an attempt that it declined after output started. Declined before any output, it is billed only for some refusal categories, and that list may change. The tokens are reported either way. ([Refusals and fallback](https://platform.claude.com/docs/en/build-with-claude/refusals-and-fallback), checked on 2026-12-14)
- Cache reads have no fixed ratio to the input price: 5% for Claude Opus 5.5, 10% for Claude Opus 5. Writes for five minutes and for an hour have different prices. ([Pricing](https://platform.claude.com/docs/en/about-claude/pricing), same date)
- The overview places `ModelCall` in the agent execution context.

## Goals / Non-Goals

**Goals:**

- Figures come from what the provider reports, never from the agent or the worker.
- Where the exact bill cannot be known, the cost is rather too high than too low, except for answers that break off.

**Non-Goals:**

- Matching the invoice to the cent: discounts, credits for fallback and taxes are not modelled.
- Fast mode, batches, US-only inference and prices that depend on the length of the prompt. The gateway uses none of them, and no model that answers today has such a price.

## Decisions

### Usage is stored with the runs, in the control plane

`asf-agent-execution` gets a third interface for callers in other processes, beside `RunQueue` and `RunAccess`: `UsageLedger.record(ModelCallUsage)`. It is served as `PUT /runs/{id}/model-calls/{callId}` and implemented by `HttpUsageLedger` in the client module. `asf-llm-gateway-core` uses the `api`, as `asf-tool-gateway-core` does with `RunAccess`, and the gateway's runtime wires the client.

The run already knows work item, stage and role, so the gateway sends none of them, and the report needs no data of another context.

Alternatives:

- **`asf-llm-gateway-persistence`, as planned in the target structure.** The gateway would get a database connection. Then the process with the model credentials also has access to all state, "only the control plane holds state" no longer holds, and the gateway still lacks role and work item.
- **The worker reports the usage with its result.** Nothing is reported when a worker dies, and the worker is not trusted.

### A model call is its own aggregate

`ModelCall` has an ID, its run, the time of the answer and one `ModelUsage` per attempt: model, uncached input, cache writes, cache reads, output and cost. It is not part of `Run`: usage must also be accepted after a run has ended, and must not wait for the lock on the run.

`RecordModelCallCommand` loads the run, and answers "unknown run" if there is none (404). `ModelCallRepository.insertIfAbsent` stores the call and appends `ModelUsageRecorded(callId, runId, workItemId, stage, agentRole, answeredAt, usages)` in one transaction, but only if the ID is new. Nothing subscribes to the event yet; `add-run-budgets` will.

Migration `V4` adds `model_call` (ID, run, time) and `model_usage` (call, position, model, tokens, cost), with an index on the run. Cost is `numeric` and null if the model had no price.

Alternative: **add up totals in the row of the run.** Cheaper to read, but a repeated report would count twice, and the figures per model and over time would be lost.

### The provider adapter reports every attempt

`ModelAnswer` gets `List<TokenUsage> usages`, with five token counts per attempt, as writes for five minutes and for an hour have different prices. `AnthropicModelProvider` fills it from `usage.iterations`, or from `usage` if there are none.

Attempts that were declined before any output count in full, although some of them are not billed. The refusal category would be needed to tell them apart, it is not reported per attempt, and the list of billed ones changes.

`send` keeps the latest usage that the stream reported. If the stream breaks off, `ModelFailure` carries it, and the handler records it before it throws on. Output tokens are then too low, because the provider reports the final number only at the end. An error without an answer carries no usage.

`Completion`, the contract with the worker, stays as it is.

### The gateway computes the cost when the call ends

Prices are in `config/model-prices.yaml`, beside the other configuration, read at startup; `ASF_MODEL_PRICES_FILE` names another file. Each model has five prices in dollars per million tokens, with the date they were checked in a comment. All five are written out, because the ratios differ per model. The file starts with the default model and the Claude models that the API may fall back to:

| Model | Input | Cache write, 5 min | Cache write, 1 h | Cache read | Output |
| --- | --- | --- | --- | --- | --- |
| `claude-opus-5-5` | 4 | 5 | 8 | 0.20 | 20 |
| `claude-opus-5` | 5 | 6.25 | 10 | 0.50 | 25 |
| `claude-opus-4-8` | 5 | 6.25 | 10 | 0.50 | 25 |

The project owner updates the file through review, like the repositories. `PriceList` in the core multiplies with `BigDecimal`, without rounding. The cost is stored, so a new price does not change the past.

The gateway does not start if the model in `ASF_LLM_MODEL` has no price, or if the file is missing: otherwise no cost would be known at all. It cannot know all fallback models in advance, and an answer must not be lost over a missing price. So their usage is stored without a cost and logged as a warning.

Alternatives:

- **Prices as constants in the code.** A new price would need a release.
- **Compute the cost when a report is read.** Every old price would have to be kept with its dates.
- **Ask the provider's cost API.** It needs an admin credential, knows no runs and is not immediate.

### Usage is delivered in the background

`UsageRecorder` in `asf-llm-gateway-core` logs each call with its ID, tokens and cost, puts it in a queue and returns. One thread delivers the queue in order and retries a failed delivery with growing delays up to 30 seconds. The call ID is made in the gateway, so a repeated delivery is harmless. An unknown run is logged and dropped, because a retry cannot help.

When the gateway stops, it tries for up to 5 seconds to empty the queue, and logs how many calls are left. The log replaces the line that `AnthropicModelProvider` writes today.

Alternatives:

- **Store the usage before the answer is returned.** While the control plane is down, a paid answer would have to wait or be thrown away.
- **Keep the queue in a file.** It would survive a crash, but the gateway would hold state. The log already has the figures.

### The report is an endpoint next to the changes

`GET /work-items/{id}/usage` answers with a total and one entry per run, oldest first. Each has the number of calls, the four token counts (cache writes added up), `costUsd`, `costComplete` and the models. A run entry also has run ID, stage, role, status and number of attempts. `costUsd` is the sum of the known costs, and `costComplete` is false if any attempt had no price.

`FindUsageQuery` reads it with one query over runs, calls and usages. Runs without calls appear with zeros. Agent execution does not know which work items exist, so an unknown ID gets an empty report, not 404.

Alternative: **add the cost to `GET /work-items/{id}`.** Work management would have to ask agent execution, only for convenience.

## Risks / Trade-offs

- [The gateway crashes while usage waits in the queue, and it is missing from the reports] → This needs a crash within moments of a call, or during an outage of the control plane. The log of the gateway still has the figures.
- [A crash of the gateway in the middle of an answer loses the usage of that call] → Accepted; nothing has been reported by then.
- [Prices become outdated without anyone noticing] → The file states its date and source, and the README tells the owner to check it when changing the model.
- [Cost differs from the bill] → Documented: refusals that are not billed and fallback credit make it too high, answers that break off too low.
- [An installation with another model in `ASF_LLM_MODEL` does not start after the upgrade] → The message names the model and the file.
- [Anyone who reaches the control plane can record false usage] → As for all its interfaces, until `authenticate-services`.
- [One row or more per model call, up to 100 calls per run] → Small rows without content. Removing old ones is not needed yet.

## Migration Plan

- `agent_execution` gets `V4`, which only adds tables. Runs from before the upgrade show no calls.
- `dbos.application.version` stays the same, as no workflow changes.
- Upgrade the control plane before the gateway: an older control plane answers 404 to the new path, and the gateway would drop the usage as that of an unknown run. An older gateway works with the new control plane, without metering.
- Put `config/model-prices.yaml` in place before the gateway starts.
- Going back needs no preparation: an older control plane ignores the new tables, and no one subscribes to the event.
