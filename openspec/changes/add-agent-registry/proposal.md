# Proposal

## Why

An agent is a prompt file and a tool list, read at startup by the worker and the tool gateway separately, while the model and effort are one setting of the LLM gateway for all roles. Nothing records which combination did a piece of work, so a change in quality cannot be linked to a change in the agent, and there is no way to go back.

## What Changes

- Describe each agent in a versioned definition: prompt, model, effort, tools, limits and argument rules, one folder per version under `config/agents/<role>/<version>/`. **BREAKING**: today's `config/agents/<role>/prompt.md` and `tools.yaml` move to `<role>/1.0.0/`.
- The control plane alone reads and publishes the definitions. A published version never changes; new work uses the highest version on disk, and removing a version's folder returns to the one below.
- A work item keeps the version of each role that its first run of that role used, through every attempt, rework round and round of pull-request feedback.
- The worker, the tool gateway and the LLM gateway apply the version of the run, which the control plane hands them, instead of reading files or settings of their own.
- The model and effort come from the version. **BREAKING**: `ASF_LLM_MODEL` and `ASF_LLM_EFFORT` are removed.
- Definitions are checked against a catalogue of the tools and their arguments when they are published, instead of when the tool gateway starts.
- The version of each agent is shown with a work item.

## Capabilities

### New Capabilities

- `agent-registry`: versioned agent definitions, the version each work item uses, and their application in every process of a run

### Modified Capabilities

None.

## Impact

- **Configuration:** `config/agents/` is restructured; `ASF_LLM_MODEL` and `ASF_LLM_EFFORT` are removed.
- **Code:** a registry and the pins of work items in `asf-agent-execution` (core, persistence, a migration); `RunGrant`, the claim of a run and the budget check carry the parts of the version that each process needs; `PromptDirectory` and `ToolPolicyFiles` go; the LLM gateway routes per run; the workflow check of agent roles uses the registry.
- **New module:** `asf-tool-gateway-api`, the catalogue of tool names and arguments.
- **Other changes:** `route-models-by-role` no longer needs to choose the model from the agent definition; `evaluate-agents` and `add-agent-console` build on the registry.
- **Roadmap phase:** 1
- **Depends on:** nothing
