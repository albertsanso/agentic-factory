# Proposal

## Why

Agents have four built-in tools, which all act inside their sandbox. Other systems, such as documentation or an issue tracker, cannot be offered to them without writing a tool in Java.

## What Changes

- Offer tools of configured external MCP servers through the tool gateway, under the rules that hold for every tool: the list of the agent version, limit, argument rules, record and untrusted marker.
- Let a person with the approver role `security` approve each tool as it was seen, and withhold it when its description or schema changes, until somebody approves it again.
- Offer a server only to runs of the repositories that its configuration names.
- Offer only tools that read. The factory asks the approver to confirm it and refuses tools that say otherwise.
- Keep secrets that were redacted for the model out of calls to external tools. Today every tool call gets the real values back.
- Give the tool gateway a way to the internet only in deployments that use such servers.

Not in this change:

- **Tools that write.** Everything an agent does today ends in a sandbox and waits for gates. A write to another system happens before any gate, survives a failed attempt, and happens again with each new attempt, replay or evaluation. `respond-to-incidents` needs such actions and has to bring their approval.
- Servers started as a local process (stdio), and sign-in with OAuth.
- Resources, prompts and requests of the server to the client (sampling, elicitation).
- A screen for approvals. Like policies, they are made over the API. The agent console shows which tools are withheld.
- Agents that use such a tool: the shipped configuration names no server, and no shipped agent version changes.

## Capabilities

### New Capabilities

- `external-tools`: offering tools of external MCP servers

### Modified Capabilities

- `model-redaction`: arguments of external tools keep their placeholders
- `tool-governance`: argument rules look into lists and objects
- `agent-registry`: definitions may name configured external tools
- `factory-deployment`: credentials of external servers, and the way out of the tool gateway

## Impact

- **Affected:** New `asf-tool-gateway-adapter-mcp`; `asf-tool-gateway` (api, core, MCP server, runtime); `asf-agent-execution` (registry of external tools, grant of a run, definition check); `asf-llm-gateway-core`; `asf-control-plane-runtime`; the agent console of the portal; `deploy`. New file `config/tool-servers.yaml`. No new library: the MCP SDK is there. Workers stay as they are.
- **Roadmap phase:** 2
- **Depends on:** `govern-tool-calls`
- **Decided:** approvals belong to the approver role `security`, as for policies, because an external tool is a new way for code to leave the factory. Operators can withdraw one, and cannot approve.
