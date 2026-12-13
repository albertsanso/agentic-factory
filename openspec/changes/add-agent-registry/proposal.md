# Proposal

## Why

An agent is a prompt file and a tool list, read at startup. Runs do not record which version of them was used, so a quality change cannot be linked to a prompt change, and there is no way to go back.

## What Changes

- Describe each agent in a versioned definition: prompt, model, effort, tools and limits.
- Record the version with every run.

## Capabilities

### New Capabilities

- `agent-registry`: versioned agent definitions

### Modified Capabilities

None.

## Impact

- **Affected:** `config/agents/`, `PromptDirectory`, `ToolPolicyFiles`, `asf-agent-execution-core` (registry).
- **Roadmap phase:** 1
- **Depends on:** nothing
