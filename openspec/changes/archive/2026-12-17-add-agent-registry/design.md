# Design

## Context

Today three processes each read their own part of an agent (see proposal.md - Why):

```
 config/agents/<role>/prompt.md --> agent-worker   PromptDirectory, at startup
 config/agents/<role>/tools.yaml --> tool-gateway  ToolPolicyFiles, at startup;
                                                   ToolGateway checks tools and
                                                   rule arguments against its tools
 ASF_LLM_MODEL / ASF_LLM_EFFORT --> llm-gateway    one ModelRoute for every call
 control plane: RunTask(workItemId, stage, agentRole, ...)  no version
```

Constraints that shape the approach:

- Each of the three processes already asks the control plane about every run it serves: the worker claims it (`RunQueue`, `ClaimedRun`), the tool gateway resolves the run token (`RunAccess` -> `RunGrant`), and the LLM gateway checks the budget (`BudgetGuard` -> `BudgetCheck`, remembered by `RunAllowance` while the control plane is unreachable).
- Workflow definitions already solve the same problem for the process: files per version, published at startup into the database, immutable, highest version wins, a work item keeps its version. Agents should behave the same way so that there is one model to learn.
- `api` modules depend only on the kernel; another context's `core` may use them.

## Goals / Non-Goals

**Goals:**

- One reader of agent definitions, so that no two processes can disagree about a run's version.
- Rollback by configuration, and several versions of a role on disk at once, which `evaluate-agents` needs for canaries.

**Non-Goals:**

- Choosing a version other than the highest (canary, shadow, share of work): `evaluate-agents`.
- A second model provider and failover: `route-models-by-role`.
- Editing definitions without a pull request: `add-agent-console`.
- Re-pinning a running work item to another version.

## Decisions

### 1. The control plane owns the registry and hands each process its part

```
 config/agents/<role>/<version>/agent.yaml + prompt.md
          | read only by the control plane, published at startup
          | checked against the tool catalogue (asf-tool-gateway-api)
          v
 asf-agent-execution: agent_versions (immutable) + agent_pins (workItemId, role) -> version
    |                       |                          |
 ClaimedRun              RunGrant                   budget answer
 prompt                  tools, limit, rules        model, effort
    v                       v                          v
 agent-worker            tool-gateway               llm-gateway (cached per run,
                                                    next to the remembered allowance)
```

The registry lives in `asf-agent-execution`, which already owns runs, their tokens and their claims. Each answer carries only what its receiver needs: the tool gateway has no use for the prompt, the worker none for the tool rules. `PromptDirectory` and `ToolPolicyFiles` are removed; the worker and the tool gateway no longer need `ASF_AGENTS_DIR`.

The tool policy travels in `RunGrant`, not in the admission of a tool call, because MCP `tools/list` needs the list of tools before any call is admitted.

The LLM gateway gets the model and effort with the budget answer, and keeps them per run with the allowance it remembers. A run's version never changes, so the cached route is never stale, and a run without any earlier budget check already waits (run-budgets), so there is no call without a route. `maxOutputTokens` stays gateway configuration: it protects the gateway, not the behaviour of an agent. The budget check belongs to `asf-governance`; the control-plane endpoint that answers it adds the route from `asf-agent-execution` to its answer, so that the gateway still makes one request.

*Alternative:* each process keeps reading files and the run carries a version and a content hash that a process checks. Rejected: a rolling restart becomes a window of refused runs, every process needs the files on disk, and files read at startup cannot serve two versions of a role at once.

### 2. Versions are pinned per work item

The first run of a role in a work item writes a pin `(workItemId, role) -> version`; the run records the version, and later runs of that role in the work item take it from the pin. Writing the pin and creating the run happen in one transaction; a repeated `RequestRun` finds the pin and reuses it, so the step stays idempotent.

Pinning per work item keeps rework coherent (the Coder and the Tester exchange findings and tests across rounds) and gives each outcome one set of versions, which is what `evaluate-agents` compares. It matches how a work item keeps its workflow version.

*Alternative:* pin per run, across its attempts only. Rejected: a work item's result could mix versions, and canaries would need their own rule for which work goes where. The cost of the choice is that a long-lived work item, such as a pull request that keeps getting feedback, keeps an older prompt after a fix.

### 3. Workflows name roles, the registry names versions

Workflow definitions keep `agent: coder`. The registry picks the highest published version when it pins a role. Naming versions in workflows would force a new workflow version for every prompt change and fix the version where `evaluate-agents` needs to choose it. The workflow check that rejects an unknown role asks the registry whether the role has a version.

### 4. One folder per version

```
config/agents/coder/1.0.0/agent.yaml   model, effort, tools, limits, rules
config/agents/coder/1.0.0/prompt.md
```

`agent.yaml` is today's `tools.yaml` with `model` and `effort` added, and the same rule that an unknown key stops publishing. Publishing works as for workflows: compare by number, reject a published version whose content (the hash of both files) changed, publish nothing if any definition is invalid. A version that is removed from disk stays in the database, so work pinned to it finishes.

*Alternative:* one live folder per role with a `version` field, old versions only in the database. It gives clean Git diffs between versions, but no rollback by configuration and no two live versions. Reviewers compare versions with `diff -r`.

### 5. A shared tool catalogue checks definitions when they are published

A new module `asf-tool-gateway-api` holds the names of the tools and of their arguments. The control plane checks definitions against it when it publishes them. The tool gateway refuses to start if the tools it implements do not match the catalogue, which catches a tool that was added or renamed in one place only. The `tool-governance` rule that an unknown tool or argument stops the system from starting still holds: now the control plane does not start.

*Alternatives:* check only the form and let the tool gateway reject a grant with an unknown tool. Rejected: a mistake surfaces as a failed run, which is what `ToolPolicyFiles` was written to prevent. Or let the tool gateway send its catalogue to the control plane at startup. Rejected: publishing would wait for a less trusted process.

### 6. A version must use a model that has a price

The gateway used to refuse to start when its one model had no price. With the model in the definition, the control plane checks it instead: it reads the model names of the price list and publishes no version with another one, as such calls would count as free against every budget. It reads only the names; the prices stay with the gateway. A removed version that running work still uses is not checked again, and neither is a model that the API falls back to, as before.

## Risks / Trade-offs

- [The control plane and the gateway read different price lists] -> Both are deployed from the same repository.
- [Each claim, grant and budget answer grows by the prompt or the policy] -> They are small next to a model call; each process receives only its part.
- [The catalogue and the tools are written twice] -> The tool gateway's startup check fails on any difference, and every process is built from the same repository.
- [A long-lived work item keeps an outdated prompt] -> Accepted for now; re-pinning is a later operator action.
- [An LLM gateway that lost its cache while the control plane is down cannot route] -> The same run cannot pass its budget check either and waits, as today.

## Migration Plan

1. Move `config/agents/<role>/prompt.md` and `tools.yaml` to `<role>/1.0.0/`, with `tools.yaml` renamed to `agent.yaml` and the model and effort of the current `ASF_LLM_MODEL` and `ASF_LLM_EFFORT` defaults added.
2. A Flyway migration in the `agent_execution` schema creates the versions and pins, and pins every work item that already has runs to `1.0.0` of each role it ran. Runs that exist record `1.0.0`.
3. Remove `ASF_LLM_MODEL`, `ASF_LLM_EFFORT` and the worker's and the tool gateway's `ASF_AGENTS_DIR` from configuration, README and `Factory` in the end-to-end tests.
4. All five processes are deployed together, as now. Rollback of the release is a database restore; rollback of an agent is removing its newest folder.
