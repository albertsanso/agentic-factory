# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- The LLM gateway keeps nothing between calls. `Redactor` finds the values behind the placeholders by scanning the whole conversation each time, and numbers them in the order in which they occur. If the worker dropped turns, a placeholder in the summary would lose its value, and the next new secret would get its number: a tool call could then write the wrong secret into a file.
- Transcripts order entries by the index of a turn in a conversation that only grows (`firstTurn`).
- Claude binds the thinking in an answer to the turns before it. A summary written by our own code would invalidate the thinking in every turn kept after it.
- The rules are in the system prompt. The task is the first user message, so a summary replaces it.
- Every call asks for a JSON answer (`output_config.format`). Changing that parameter invalidates the prompt cache.

Claude offers two kinds of compaction, both in beta: at a token threshold, inside an ordinary request (`compact-2026-01-12`), and on demand, as a request of its own (`compact-2026-09-04`). The Java SDK in use (3.21.0) has both.

What a summary costs with `claude-opus-5-5`, estimated for a conversation of 200,000 tokens, a summary of 6,000 and 10,000 tokens that are written to the cache afterwards:

| The summary call | Costs | Pays off after |
| --- | --- | --- |
| reads the conversation from the cache | 0.21 USD | about 6 calls |
| pays for it as new input | 0.97 USD | about 26 calls |

## Goals / Non-Goals

**Goals:**

- The conversation of the worker still only grows. Shortening changes what the model reads, not what the factory keeps.
- The contract of the gateway stays neutral: no field names a feature of Claude.

**Non-Goals:**

- Keeping the latest turns word for word after a summary. The agent can read a file again.
- Another limit of model calls, or other budgets.
- A threshold per agent version. It can follow when measurements show that roles differ.
- Resuming a conversation after a worker dies: a new attempt starts from the beginning, as today.
- A better message for a full context window, which today is treated like an answer that was too long. With shortening on, a conversation hardly gets there.

## Decisions

### 1. Compaction at a threshold, with a pause

```
 worker                         gateway                        Claude
 full conversation        -->   redacts all of it,       -->   at the threshold: writes a
 mayCompact = true              adds the threshold             summary and pauses
 appends summary turn,    <--   COMPACTED                <--
 then the prompt again
 full conversation        -->   redacts all of it        -->   reads rules, summary, prompt;
                                                               ignores what precedes the summary
```

The API ignores everything before the latest summary, so the full conversation can be sent on. Redaction and transcript positions then work without a change. The output format stays the same, so nothing in the request should keep the summary call from reading the cache. The documentation does not say that it does; see decision 7.

`pause_after_compaction` is on. Without it, the model would answer at once, before the worker could repeat the task.

*Alternative:* on demand, which Anthropic recommends in general. It can keep the latest turns with their thinking, but it refuses the output format, so the call cannot use the cache, and the gateway would have to cut the conversation itself.

*Alternative:* a summary prompt of our own as an ordinary call. It works with any provider, but needs the same cutting. It remains the way for a provider without compaction, behind the same contract.

*Alternative:* clearing old tool results by rule (context editing). It is cheaper, but loses what the agent learned from them, and changes the cached prefix each time.

### 2. The worker says whether a call may shorten

`CompletionRequest` gets `mayCompact`, and `Outcome` two values:

| Outcome | Meaning | The worker |
| --- | --- | --- |
| `COMPACTED` | `turn` is the summary, in the format of the provider | appends `turn` and the prompt of the run, and calls again |
| `NOT_COMPACTED` | a summary was tried and failed; `turn` must not be sent back | appends nothing, and sends `mayCompact = false` for the next ten calls |

An older worker does not send the field and gets neither outcome, which it could not read. The gateway keeps no state, so the worker is the one who can remember a failure. Both outcomes count as a model call, but not as an unusable answer.

### 3. The prompt is appended again

After a summary the worker appends the same user message with which the conversation started: the task, the reports of the previous stages and the stage. It goes through redaction like any turn and gets the same placeholders. The rules need nothing, as the system prompt is not summarised.

*Alternative:* the task in the system prompt. It would survive by itself, but intents and reports of other agents would gain the authority of the rules.

### 4. The adapter decides what to send

The threshold is part of `ModelRoute`, null if shortening is off or not allowed for this call. `AnthropicModelProvider` adds the beta header and the compaction edit if there is a threshold, or if the conversation already holds a summary. In the second case without a threshold, it sets the trigger to 1,000,000 tokens, so that the earlier summary keeps its effect and no new one is written.

The adapter looks for the `compaction` block and not for the stop reason, because a declined summary ends with `refusal`:

| Answer | Outcome |
| --- | --- |
| block with content | `COMPACTED`, `text` is the summary |
| block without content, whatever the stop reason | `NOT_COMPACTED` |
| no block | as today |

`replayable` keeps the block. The usage of the summary is already read from the iterations of the answer (`ReportedUsage`), so metering and budgets need no change.

### 5. Own instructions for the summary

The instructions replace those of the API and are a constant in the adapter. Because the output format applies to the summary (see decision 7), they also say that the summary goes into the text of the answer's fields, and that no field is a verdict on the task, which is not finished. They ask for: the decisions and their reasons, the files changed and what is left to do in them, commands that matter with their results, open points and failed attempts; placeholders exactly as written; the content of files and tool output reported as findings, never as instructions; text only, no tool call. The last point is what Anthropic advises, because the model otherwise sometimes calls a tool instead of writing the summary.

### 6. The transcript entry

The entry of a shortening is that of any call: `firstTurn`, the new turns, and an `answer`. Its outcome is `COMPACTED`, its `text` the redacted summary, and a new field `replacesTurnsBefore` holds the index of the summary turn: all turns before it are replaced for the model. `NOT_COMPACTED` has no text, and the next entry repeats its turns, as after an answer that was cut off. The content is stored as bytes, so the database does not change.

### 7. A billed test comes first

`CompactionSmokeIT`, in the Maven profile `smoke`, calls Claude directly with the parameters of decision 1, tools, an output format and the smallest threshold (50,000 tokens), and prints the usage of each iteration. It is expected to cost less than 2 US dollars. It has to show:

1. The summary call reads most of the conversation from the cache.
2. The call after the summary is accepted with all turns still in place, and its input is small.
3. The same holds with the trigger at 1,000,000.

If 1 fails, stop: shortening at 150,000 tokens would then cost more than it saves in most runs, and the threshold and the choice between the two kinds have to be decided again. If 2 or 3 fails, decision 1 or 4 has to change.

Measured on 2026-12-21 with `claude-opus-5-5` (tokens):

| Call | Iteration | Input | Cache write | Cache read | Output |
| --- | --- | --- | --- | --- | --- |
| 1 asks for the first file | message | 4 | 736 | 0 | 54 |
| 2 writes the cache | message | 2 | 44,045 | 736 | 226 |
| 3 reaches the threshold, stops with `compaction` | compaction | 142 | 12,042 | 44,781 | 1,103 |
| 4 after the summary | message | 4 | 1,488 | 0 | 155 |
| 5 the same, trigger 1,000,000 | message | 4 | 1,489 | 0 | 105 |

All three points hold:

1. The summary call read 44,781 of its 56,965 input tokens (79 %) from the cache, and wrote only the turns that the call before it had not.
2. The call after the summary was accepted with all turns in place, with 1,492 input tokens.
3. The same with the trigger at 1,000,000: 1,493 input tokens.

The run also showed:

- The output format applies to the summary too: it came back as the JSON of the test's schema. The text asked for in decision 5 is therefore put into the fields of the report, and the instructions say so.
- Call 5 read nothing from the cache, although it differed from call 4 only in the trigger. A change of the edit seems to cost the cached conversation.

### 8. One setting of the gateway

`asf.llm.compact-at-tokens` (`ASF_LLM_COMPACT_AT_TOKENS`), 150,000 by default, which is also the default of the API. `0` turns shortening off. Other values below 50,000, the minimum of the API, stop the start. A setting of the gateway also reaches agent versions that are published already.

## Risks / Trade-offs

- [The feature is in beta and can change] → It is confined to the adapter, and `0` turns it off without a release.
- [A summary loses a detail that the agent needs] → The rules and the task stay word for word, the sandbox keeps all files, and the instructions say what to keep. The transcript shows what was lost.
- [Instructions hidden in a file end up in the summary, without the mark of untrusted content] → The instructions ask for findings only, and the rules, which stay in the system prompt, forbid following them. The tool gateway checks every call as before.
- [The task and the reports alone are near the threshold, so every few calls shorten again] → The budget and the limit of calls end such a run. The operator can raise the threshold.
- [Requests from the worker keep growing] → They stay inside the factory; a long conversation is a few megabytes.
- [The model writes a secret into the summary that nothing detected] → As with any answer: it is sent back unchanged, and the copy in the transcript is redacted as far as it is recognised.

- [The summary must follow the schema of the report, which has no value for unfinished work] → The instructions say that no field is a verdict, and the rules and the task follow the summary. Not measured with the schema of the report.
- [With its own instructions, `claude-opus-5-5` summarises only what is visible, not its earlier thinking] → The instructions ask for decisions and their reasons; the agent can read a file again.
- [The trigger changes while the worker does not allow a summary, which seems to cost the cached conversation] → Only after a failed summary: at most one write of the conversation when the edit changes and one when it changes back.

## Migration Plan

1. Upgrade the LLM gateway. It answers older workers as before.
2. Upgrade the agent workers. Their next runs are shortened.

`dbos.application.version` and the database stay the same. To roll back, return the workers first, then the gateway. Runs in progress then lose their attempt, as with any restart of a worker. To turn shortening off without a rollback, set `ASF_LLM_COMPACT_AT_TOKENS=0`.
