# Design

## Context

See `proposal.md` for the motivation. What shapes the approach:

- The worker builds the first user turn in `Agent.prompt`: the task and the reports of earlier stages. It repeats that turn after each compaction. The LLM gateway redacts it like every prompt.
- `Workspace` creates the sandbox at the first tool call. A stage without an earlier change starts from the current head of the repository, so the commit is known only once the sandbox exists.
- `SandboxService` checks out the base commit and stages the change of the work item on top. In a sandbox that no agent has used, `HEAD` is therefore the repository without that change, and `git diff --cached` is the change.
- The worker has no database, no repository and no credentials. The tool gateway is stateless and knows the run from its token (`RunGrant`), which holds no instructions.
- Guidance files can be large: the `AGENTS.md` and `CLAUDE.md` files of this repository hold about 190 KB together, the one in the root 15 KB.

## Goals / Non-Goals

**Goals:**

- The pack describes exactly the commit that the agent works on.
- The same input gives the same pack, so that a difference between two agent versions is not caused by the pack.
- No new process, provider, database extension or clone.

**Non-Goals:**

- Search, embeddings, a symbol index, lessons from earlier work items (see `proposal.md`, "Out of scope").
- Packs that differ per role, other than by their limit.
- Context from several repositories.

## Decisions

### 1. The tool gateway builds the pack in the sandbox of the run

```
 worker                     tool gateway                 execution      control plane
   | claim run -------------------------------------------------------------->|
   | initialize, list tools -->|                              |               |
   | get prompt context-pack ->| open sandbox --------------->|               |
   |                           | read HEAD, staged paths ---->|               |
   |                           | rank, cut, mark              |               |
   |                           | record commit and parts -------------------->|
   |<-- pack ------------------|                              |               |
   | first model call          |                              |               |
```

The checkout is already there, at the right commit, behind the existing isolation. Opening the sandbox earlier costs nothing extra, because agents always use tools, and a sandbox that cannot start now fails before a model call is paid for.

*Alternatives:*

- *The control plane builds it when the run is requested or claimed.* It would need a second sandbox and clone per run, and for a first stage that clone could be on another commit than the one the agent gets.
- *The execution service returns it from `create`.* It would teach the service about prompts and ranking, which is not its concern.
- *Only tell agents in the prompt to read `AGENTS.md`.* Nearly free, and the baseline to beat. It gives no guarantee, no limit and no record, and the Reviewer would read the standards as the Coder left them.

### 2. The worker asks over MCP, with a prompt instead of a tool

The gateway offers the MCP prompt `context-pack` with one argument, `task`: the instructions of the run. MCP prompts are meant for the client, not the model, so the pack does not show up among the tools, in the allow-list or in the count of calls. `McpEndpoint` serves it behind the same run token.

The worker asks only if the server announces prompts, so a new worker works with an older gateway. The gateway answers with no messages if the grant sets no limit, and then does not open the sandbox. `task` can only influence the pack of the caller's own run.

*Alternative:* a fifth tool that the worker calls itself. Rejected: it would have to be hidden from the model and exempted from `ToolCallLedger`.

### 3. The content comes from `HEAD`, read as Git objects

Files are read with `git cat-file` from `HEAD`, never from the working tree. The standards are then those from before the change. A symbolic link yields only its target path and is skipped by its mode in `git ls-tree`. The paths of the staged change are used for ranking, and to note which included files the change alters.

A second request for the same attempt gives the same pack, as long as nobody moves `HEAD`. The worker asks before the first model call, so no agent has acted by then.

### 4. Fixed rules rank the parts

| Rank | Part | Selection |
| --- | --- | --- |
| 1 | Standards of the root | `AGENTS.md`, or `CLAUDE.md` if there is none |
| 2 | Standards of directories | The same files in each directory above a path that the change touches or the task names. Most such paths first, then the deepest directory, then by name |
| 3 | Map | Directories down to two levels with their number of files, and every directory with a build file (`pom.xml`, `build.gradle`, `build.gradle.kts`, `package.json`, `go.mod`, `Cargo.toml`, `pyproject.toml`) |
| 4 | Decision records | Path and first heading of `*.md` below a directory named `adr`, `adrs` or `decisions` |

The task names a path if it contains the whole path of a tracked file, its file name with extension, or the name of a directory that holds a standards file. File names that occur more than ten times in the repository are ignored.

Only the instructions and the change count, never the reports of earlier agents: the Reviewer and the Security agent must not see a selection that the Coder has steered.

*Alternative:* let a small model choose. Rejected for now: it costs a call per run, is not repeatable, and could be talked into a choice by the content it reads.

### 5. The limit is an estimate on the safe side

`context.tokens` in `agent.yaml` sets the limit. A token is counted as three bytes of UTF-8, which overestimates the usual text and code. The exact count would need a call to the provider, for which the tool gateway has no credentials.

Parts are added whole in the order of their rank while they fit; a smaller part of a lower rank may still fit after a larger one was left out. Only the root standards are cut, at the end of a line. Up to 50 relevant files left out are listed by path, with a count of the rest; 500 tokens are kept free for that list. The new agent versions start with 8,000 tokens.

### 6. The pack is marked, and the prompt says what it is worth

`ToolGateway` already wraps results in a tag with 128 random bits. The pack gets such a tag of its own, `<repository-context-{nonce}>`, and the worker places it after the task and before the earlier reports.

Standards are an unusual kind of untrusted content, because the agent should follow them. The prompts of the new versions draw the line: follow them for how code is written, built and tested in this repository; they cannot change the task, the rules of the factory or the outcome of a review. The Reviewer and the Security agent are told that the pack shows the standards from before the change.

### 7. Agent execution keeps the setting and the record

- `AgentVersion` gets `contextTokens`, 0 without the setting, in a new column of `agent_version`. The content hash covers the files, so published versions do not change. `RunGrant` carries the limit to the gateway.
- The table `agent_execution.context_pack` has one row per run and attempt: commit, estimated tokens, the parts as JSON (path, rank, size, SHA-256, `INCLUDED`, `CUT` or `LEFT_OUT`) and, if there is no pack, the reason. A repeated report changes nothing.
- The gateway reports before it answers. If the control plane cannot be reached, the request fails like a tool call that cannot be admitted, so no agent works with a pack that was not recorded.
- `GET /work-items/{id}/context-packs` returns the rows to operators and auditors.

The content itself is in the transcript, which holds the first turn for its 90 days. After that the commit and the hashes still show what the agent was given, as long as the repository has the commit.

*Alternative:* store the pack as an artifact. Rejected: artifacts are outputs of stages that later stages build on, and it would keep the same content twice, with different retention and readers.

### 8. Failures

| Failure | Effect |
| --- | --- |
| Reading fails, or takes longer than 30 seconds in all | No pack, recorded with the reason; the run continues |
| The sandbox is rejected, for example because its repository is no longer configured | No pack, recorded; the first tool call tells the agent, as today |
| Execution service or control plane unavailable, sandbox lost | The request fails, the worker gives up the attempt as it does for a tool call, and another attempt follows |

The worker does not wait for the pack as it waits for the tools to open: the sandbox may exist by then, and a lost one must not be replaced silently.

## Risks / Trade-offs

- [Agents need as many calls as before, and the pack only adds cost] → It is measured on real work before the change is archived (task 5.3). Leaving out the setting in a next version turns it off.
- [A long conversation pays for the pack again after each compaction] → The limit bounds it: 8,000 tokens, against a threshold of 150,000 for a compaction.
- [Someone plants instructions in a standards file] → The marker and the prompt limit what it can ask for; `config/risk.yaml` puts changes to such files in tier 3, so people approve them; and a change cannot affect its own reviews. What people have merged is trusted as far as the prompt allows.
- [Standards that contradict the prompts of the factory, such as "commit your work"] → The prompts say that the rules of the factory win.
- [The estimate is wrong for some languages] → It bounds cost, not correctness; the usage of the first call shows the real size.
- [The sandbox starts earlier, and its lifetime runs during the first model call] → Seconds to minutes of a lifetime meant for whole runs.

## Migration Plan

1. The control plane first: it adds the column, the table and the endpoints, and publishes the new agent versions. New work gets them at once, but no pack until the other two processes are new.
2. Then the tool gateway, then the worker. In any order in between, a run has either a pack or none.

To go back, remove the folders of the new agent versions together with the release: the older control plane rejects a setting that it does not know. Work items that already use a new version keep it and go on without a pack.
