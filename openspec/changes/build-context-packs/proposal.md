# Proposal

## Why

Agents start every run without knowledge of the repository. Each of the four agents searches it again with shell commands, and nothing tells them that the team has written down its standards and decisions. No prompt mentions such files, so whether an agent follows them depends on whether it happens to find them.

## What Changes

- Give each run a context pack with its first prompt: the standards of the repository, a map of its directories and modules, and a list of its decision records.
- Rank the parts by fixed rules for the task and the change at hand, and keep the pack within a token limit that each agent version sets. Name what was left out, so that the agent can read it.
- Take the pack from the commit that the run starts from, as it was before the change under work, so that an agent cannot alter the standards that its work is judged by.
- Mark the pack as material from the repository, not as part of the task.
- Record for each attempt which parts of which commit the agent got.
- Ship new versions of the four agents that ask for a pack. Work that started with an earlier version continues without one.

## Capabilities

### New Capabilities

- `context-packs`: selecting knowledge about a repository for a run

### Modified Capabilities

- `agent-registry`: an agent version can set the size of its context pack

## Impact

- **Affected:** `asf-tool-gateway` (core, mcp-server, adapter-sandbox) builds the pack in the sandbox of the run; `asf-agent-worker` (core, adapter-mcp) puts it in the first prompt; `asf-agent-execution` holds the setting and the record; `config/agents/`.
- **Behaviour:** the sandbox of a run with a pack starts before its first model call, not with its first tool call.
- **Cost:** each run sends up to its token limit more, again after each compaction. In return it should need fewer calls to find its way, which is measured before the change is archived.
- **Roadmap phase:** 2
- **Depends on:** `add-agent-registry`, `govern-tool-calls`
- **Out of scope:** lessons from earlier work items, and an index of code with a search tool, embeddings or a process of its own for `asf-knowledge`. The measurement shows whether an index is worth a change of its own.
