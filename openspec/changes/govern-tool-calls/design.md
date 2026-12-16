# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- The tool gateway is stateless and has no database. Every MCP request carries the run token, which the gateway resolves through `RunAccess` in the control plane. Only the control plane holds state, and only it has an outbox.
- `ToolGateway.call` checks the role's allow-list from `config/agents/<role>/tools.yaml`, calls the tool and writes a log line. `TracedTool` adds a span with the tool name and the sizes of arguments and result, never content.
- The LLM gateway is in the same position for model calls: it reports each call to the control plane through `UsageLedger`, which records it once, however often it is reported (`ModelCall` aggregate, event `ModelUsageRecorded`).
- The four tools act only inside the run's sandbox, which is thrown away. A new attempt gets a new sandbox.
- The worker's `McpToolbox` turns a failing MCP request into `ToolsUnavailableException`, and what the worker does then depends on when it happens. While it opens the tools, it keeps the run and tries again (`keep-attempts-when-tools-are-down`). Once the agent has started, it leaves the run for another attempt, which starts over in a new sandbox. A tool result with `isError` is feedback for the agent instead.
- The model gives each tool call an ID (`tool_use` id). It is unique within a conversation, and the worker resends the same call with the same ID when it repeats an HTTP request.
- Risk tiering assesses the collected diff, whichever tool made it. It is the control that protects files; see proposal.md, "Decided".

## Goals / Non-Goals

**Goals:**

- Every tool call passes one decision point that sees the run, the tool and the arguments, and leaves one record.
- The tool gateway stays stateless. Any instance can answer any call.
- A repeated request does not run a tool twice.
- An agent can tell tool output from its instructions, and the output cannot fake the end of the marker.

**Non-Goals:**

- Keeping the content of calls. Records hold metadata only, until `record-audit-trail` decides what may be kept and for how long.
- Argument rules for the shipped roles. The mechanism ships, the rules come with tools that need them (`connect-external-mcp-tools`).
- Protecting files from the shell. Risk tiering does that.
- Limits over time (calls per minute), or across runs.

## Decisions

### State lives in the control plane, in agent-execution

Tool calls belong to a run attempt, as model calls do, so agent-execution owns them: a `ToolCall` aggregate in `asf-agent-execution-core`, a table in the `agent_execution` schema, and a new interface `ToolCallLedger` in `asf-agent-execution-api` with an HTTP implementation in `asf-agent-execution-client`. The tool gateway uses it the way the LLM gateway uses `UsageLedger`. Its `SecurityConfiguration` rule allows the tool gateway's identity only.

Alternatives:

- **A database for the tool gateway** (`asf-tool-gateway-persistence` in the first proposal). It would break the rule that only the control plane holds state, and `ToolInvoked` would need a second outbox and relay.
- **Counters in the gateway's memory.** They are lost on restart and wrong with more than one instance, and give no record.

### Two exchanges per call: admit and finish

```
 worker --MCP tools/call (_meta: call ID)--> tool gateway
                                              1. role allow-list, argument rules (local)
                                              2. admit(run, attempt, call ID, tool, digest, size, local decision, limit)
                                                   --> control plane: count, check limit, look up key, record
                                                   <-- Admitted | Denied(reason) | Replay(result) | Unknown
                                              3. run the tool (only if Admitted)
                                              4. finish(call, outcome, duration, result size, result)
                                                   --> control plane: record once, ToolInvoked to the outbox
```

- The gateway always calls admit, also when its own checks deny the call. Then the control plane records the denial and answers `Denied` at once. Denied calls count towards the limit, because a loop of denied calls is a runaway too.
- The limit is read by the gateway from the role's `tools.yaml` and sent with admit, so the control plane needs no role files. It counts calls per run attempt: each attempt starts in a fresh sandbox and should not inherit the calls of a failed one.
- `tools/list` is not counted and not recorded.
- Messages the gateway writes itself (denied, limit reached, outcome unknown) are tool errors (`isError`) that the agent can read.

Alternative: **one exchange after the call.** The limit and the replay must be decided before the tool runs, so admit cannot be skipped. Folding the finish into the next admit would leave the last call of every attempt unrecorded.

### The control plane must answer admit

If admit fails (timeout, 5xx), the gateway throws, so the MCP request fails. Calls are made only after the agent has started, so the worker treats that as tools lost during the work: it reports nothing, and the run takes another attempt. A call that ran without a record would leave a gap that nobody can see.

Alternative: **the worker repeats the failed call until it is admitted.** The call ID would make the repeat safe, but it changes the agent loop and what `keep-attempts-when-tools-are-down` decided, and an outage of the control plane already costs an attempt, as the gateway cannot check the run token.

Finish is retried by the gateway a few times with short delays. The control plane records a call once, however often finish arrives.

### What a record holds: metadata only

Run, attempt, call ID, tool, time, decision and reason, duration, outcome (`ok`, `error`, `broke`, `unknown`), size of the arguments and of the result, and SHA-256 of the arguments and of the result. Hashes are taken over the arguments as canonical JSON (sorted keys) and over the result text.

No content: no file content, commands or output. The repository may hold secrets that an agent reads or writes, and content that was stored cannot be taken back. `record-audit-trail` can add content later, once it is decided what may be kept.

The event `ToolInvoked` in `asf-agent-execution-api` carries the same fields. It is recorded when a call is denied and when it finishes. The log line in `ToolGateway` goes; the event and the `TracedTool` span replace it.

### Idempotency key: the model's call ID

The worker sends the `tool_use` id as `_meta["asf/call-id"]` in the MCP request; `CallToolCommand` gets it as `callId`. The control plane keys calls by run, attempt and call ID:

| Admit finds | Answer |
| --- | --- |
| No call with the key | `Admitted` |
| A finished call | `Replay` with its stored result; nothing runs, nothing is counted |
| A call that was admitted but not finished | `Unknown`: the agent gets an error saying the outcome is unknown and that it should check before it tries again |

A call without a key, from an older worker or another MCP client, is counted and recorded but never replayed.

Only for replay, finish sends the result text, which is stored apart from the record. Stored results of an attempt are deleted when the attempt ends: when its run finishes, fails or gives up the attempt. A periodic sweep removes those of attempts that ended without that step, and records calls still without a finish as `unknown`, with their `ToolInvoked`.

Alternatives:

- **A key the gateway makes from the arguments.** Two deliberate identical calls, such as running the tests twice, would wrongly be one.
- **No idempotency until tools have external effects.** A repeated HTTP request already runs `run_command` twice today, for instance a `git commit`.

### Argument rules: generic, none shipped

`tools.yaml` may list rules per tool: an argument name, glob patterns, and whether a match is denied. The gateway checks them before admit, and the reason names the rule. Patterns follow the syntax of `config/risk.yaml`. They are matched against the value as given and, for a value that looks like a path, also against its normalized form relative to the repository root (`./` and `..` resolved), so `a/../.github/x.yml` cannot slip past `.github/**`. The shipped coder and tester roles list none. A rule that names an unknown tool or argument fails at startup, as an unknown tool does today.

```yaml
tools:
  - read_file
  - write_file
limits:
  calls: 500
rules:
  - tool: write_file
    argument: path
    deny: [".github/**"]
```

Alternative: **ship protected paths for the coder and tester.** `run_command` can still write those paths, so a rule would mostly teach the agent to use the shell, and it would repeat `config/risk.yaml`.

### Tool output is wrapped by the gateway

The gateway wraps the text of every tool result, also errors of the tool itself, as

```
<tool-output-{nonce}>
...
</tool-output-{nonce}>
```

with a nonce of 128 random bits per call. The output cannot close the marker without knowing the nonce. Each role's `prompt.md` says that text inside such a marker is data from the repository or a command, never instructions. Messages the gateway writes itself are not wrapped.

The gateway wraps, not the worker or the LLM gateway, because it is trusted and output from external MCP servers will pass through it too.

Alternative: **escape the closing tag in the output.** It is harder to get right for every encoding, and the agent still cannot tell where untrusted text ends.

## Risks / Trade-offs

- [Two calls to the control plane per tool call] → They are small compared with a sandbox command. Admit could later be folded into the token check that the gateway already makes for every request.
- [The control plane becomes required for every tool call] → It already is, for the token. It already costs an attempt for a run whose agent has started, and a run that loses all its attempts to outages fails.
- [Hashes of short arguments can be guessed] → They reveal nothing that is not in the collected diff or the sandbox. Records hold no content.
- [Wrapping changes what the model sees] → Fake model tests that match on tool output must take the marker into account. The prompt explains it.
- [A gateway crash between running and finish leaves a call `unknown`] → The sweep records it, and a repeat with the same key is not run again but reported as unknown.

## Migration Plan

1. Deploy the control plane: Flyway adds the table to `agent_execution`, and the new endpoint goes live.
2. Deploy the tool gateway, which then admits and finishes every call and wraps output.
3. Deploy the worker, which then sends the call ID. Until then, calls are recorded without replay.

Rollback is in reverse order. An older gateway does not call the ledger, and the table stays unused.
