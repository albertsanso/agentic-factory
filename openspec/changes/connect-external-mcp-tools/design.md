# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- The tool gateway keeps no state. For every MCP request it asks the control plane what the run token stands for (`RunGrant`), so whatever the grant says holds from the next request on.
- `ToolCatalogue` is a constant with four tools. Agent definitions are checked against it, and `ToolGateway` does not start if its tools differ from it. `McpEndpoint` registers the tools once, at startup.
- `ToolCallLedger.admit` answers a repeated call ID before it looks at a denial of the gateway, and counts and records denied calls.
- The LLM gateway replaces secrets in what the model sees, and `Redactor.Mapping.restore` puts the real values back into the arguments of **every** tool call. With an external tool this would send out exactly the values that redaction protects.
- The worker lists the tools once per attempt. It takes a protocol error of MCP for a failure of the gateway, which costs the attempt; a result with `isError` is feedback for the agent.
- Facts about the MCP SDK 2.2.1, read in its sources: a stateless server can add and remove tools while it runs, though replacing one removes it for a moment; the tool filter applies to `tools/list` only, so a call of a hidden tool reaches our handler; a call of an unregistered tool is a protocol error; the client can limit the size of a response, and Java's `HttpClient` follows no redirect unless told to.
- Sandboxes have no network. In the deployment the tool gateway has no way to the internet either.

## Goals / Non-Goals

**Goals:**

- What an agent is offered is what a person approved, letter for letter, whatever the server says today.
- A withdrawal works at once and costs no run its attempt.
- An installation without external servers behaves and is connected as it is today.

**Non-Goals:**

- Detecting a server that keeps its description and changes what it does. Nothing on our side can see that.
- Rules that allow only certain values. Which projects or spaces are readable is a matter of the credential in the other system.
- Finding secrets that an agent writes itself, encoded or split. The approval, the size limit, the repositories and the transcript are what stands against it.
- Changing workflows or `dbos.application.version`.

## Decisions

### 1. Servers in a file, approvals in the database

`config/tool-servers.yaml`, read by the control plane and the tool gateway, as `repositories.yaml` is by the control plane and execution:

```yaml
asf:
  tool-servers:
    docs:                                  # [a-z0-9-], at most 20 characters
      url: https://docs.example.com/mcp    # Streamable HTTP
      credential: bearer                   # bearer, "header:X-Api-Key", or none
      repositories: [shop, billing]        # or "all"; there is no default
      tools: [search, get_page]
      timeout-seconds: 60                  # optional, 1 to 300
```

The shipped file has none. The control plane uses names, tools and repositories; the tool gateway uses the rest. The credential is a file named after the server in `ASF_TOOL_CREDENTIALS_DIR` (default `.asf/tool-credentials`), which only the tool gateway reads. `http` is accepted for loopback addresses, and elsewhere only without a credential.

An approval belongs in the database: it must work without a restart, name a person, and be withdrawn at once.

*Alternative:* the digest of each approved tool in the file. Git would be the approval, but withdrawing needs a restart, a changed tool stays unusable until somebody works out its digest, and the gateway would have nothing trusted to show agents while the server is down.

### 2. The registry of external tools is in agent execution

Agent execution owns which tools a run may use, the ledger of calls and the grant. It gets an aggregate `ExternalTool` (server and name):

- the definition seen last, with its digest and time
- the approved definition, with who approved it, when and why
- the withdrawal, if there was one

It is *offered* if the approved digest equals the one seen last, and it was not withdrawn since. Only the latest approval counts. Tables `external_tool`, `external_tool_definition` (insert-only, by digest) and `tool_server` (last contact, problem) in the schema `agent_execution`.

The digest is SHA-256 over canonical JSON of name, description, input schema and `readOnlyHint`: what agents get and what the approval rests on. Title and output schema are neither shown to agents nor compared.

*Alternative:* a `-persistence` module for the tool gateway. It would break the rule that only the control plane holds state.

### 3. The gateway observes, the control plane decides

```
 external server <--tools/list, every 60 s-- tool gateway --PUT /tool-servers/{server}/observation--> control plane
                                                  |                                                       |
 worker --tools/call--------------------------->  |  <--- grant: tool -> digest, or why withheld ---------+
                                                  |
                 1. granted, small enough, rules?  2. server still shows this digest (checked < 60 s ago)?
                 3. admit   4. call with credential   5. finish
```

- Every 60 seconds the gateway lists the tools of each server, all pages, and reports those that the file names, or why it could not. The control plane writes only what is new. Several gateways can report the same.
- Before a call, the gateway lists again if its last successful look is older than 60 seconds. A different digest is reported and denies the call; no answer is an error for the agent.
- Steps 1 and 2 come before `admit` and give it the reason, so a denied call is counted and recorded as every other. A repeated call ID still gets its first answer.

A notification `tools/list_changed` would need an open stream to each server and cannot be relied on.

### 4. The grant says what is offered

`RunGrant` gets `externalTools`: for each external tool of the agent version its digest, or the reason why it is withheld. `FindTokenGrantQueryHandler` works it out for each request: configured, server allowed for the repository of the run, offered, and each argument of the version's rules present in the approved schema. A rule on a missing argument would never match, so the tool is withheld then.

That one place covers runs, trials and replays. A run without a repository, a proposal, gets none.

The gateway fetches a definition that it does not have by digest (`GET /external-tool-definitions/{digest}`) and keeps it; a digest never changes its meaning.

`McpEndpoint` registers external tools while it runs, from the grant, before the request goes to the SDK. For withheld ones it registers an empty schema and hides them from `tools/list`, so that a call gets a denial and not a protocol error, also after a restart of the gateway. Exchanging a tool that is registered must not leave a gap for calls of other runs; a lock around the exchange and the lookup is enough, and the test for it must fail without one.

*Alternative:* put the definitions into the grant. Each request would carry them.

### 5. Names

An external tool is `<server>__<tool>`, such as `docs__search`: in `agent.yaml`, for the model, in records, traces and the API. Server names have no underscore, so the parts are never in doubt, and no built-in tool has two in a row. The whole must match `[A-Za-z0-9_-]{1,64}`; a tool whose name does not is refused at startup.

`ExternalToolName` in `asf-tool-gateway-api` is the only place that knows this. `AgentDefinitionCheck` gets the configured names next to `ToolCatalogue`, not the approved ones: a new installation must be able to start with a definition whose tools nobody could approve yet. `ToolScope` needs no change: an operator who adds an external tool to a role in the portal needs a second one.

### 6. Placeholders stay in external calls

`CompleteConversationCommandHandler` restores the real values only for calls whose name is not external (`ExternalToolName.isExternal`). It fails safe: any name with `__` counts, configured or not.

The LLM gateway must be replaced before the first tool is approved. The shipped order of an upgrade does that.

*Alternative:* let the tool gateway look for secrets in arguments. Its core cannot use the rules of the LLM gateway, and the value would have to be detected again after we put it there ourselves.

### 7. Who approves

Approving needs the approver role `security`, asked in the core through a port, as `ActivatePolicyCommandHandler` does. The request names the digest that the person read, so nobody approves something that changed meanwhile, and `readOnly: true` as a confirmation. The approval is refused if

- the digest is not the one seen last
- the server says `readOnlyHint: false`
- the description has more than 4,000 characters or the definition more than 32 KB
- the schema is not an object schema, or refers to something outside itself

Withdrawing is open to operators too: stopping a leak should not wait for one person.

| Request | Who | Answer |
| --- | --- | --- |
| `GET /external-tools` | requester, operator, auditor | servers with last contact and problem; tools with state, reason, approved and present definition |
| `POST /external-tools/{name}/approvals` `{digest, readOnly, reason}` | security approver | 204, 400, 403, 404, 409 |
| `POST /external-tools/{name}/withdrawals` `{reason}` | security approver, operator | 204, 400, 403, 404 |
| `PUT /tool-servers/{server}/observation`, `GET /external-tool-definitions/{digest}` | tool gateway | 204; the definition |

The events `ExternalToolWithheld`, `ExternalToolApproved` and `ExternalToolWithdrawn` go to the journal with name and digests, without the text of the server or the reason. `ExternalToolWithheld` is recorded once per change. `GET /agent-decisions` names withheld and waiting tools, so that an operator sees them on the dashboard and can ask a security approver.

### 8. The call

`asf-tool-gateway-adapter-mcp` holds one client per server, made on first use, with no capabilities declared, so a server can ask nothing of us.

- **Sent:** tool name and arguments. No trace headers, no `_meta`, no ID of the run. Arguments have at most 8,000 bytes as canonical JSON.
- **Received:** at most 2 MB. Text goes to the agent, cut in the middle at 30,000 bytes, as for commands; `structuredContent` as JSON if there is no text; for other content a note with its type.
- **Failure:** timeout, refused connection, protocol error and an answer that is too large become `ToolResult.error`, which names the server. It never throws, so no attempt is lost. A lost session is opened again once and the call repeated, which is safe for tools that only read.
- **Credential:** its value is replaced in everything that comes back, errors included, before anything logs or returns it.

External servers do not count for readiness.

`ArgumentRule` looks at every scalar inside lists and objects. Today it matches the text of the whole value, which a pattern can miss.

### 9. Deployment

`prepare.sh` copies `.asf/tool-credentials` into the secrets of the tool gateway. `compose.yaml` mounts `config/tool-servers.yaml` into the control plane and the tool gateway. The way out is in a file of its own, `deploy/compose.tool-servers.yaml`, with a network `egress-tool-gateway`, which operators add with the existing `ASF_COMPOSE_FILES`. Without it, configured servers show as unreachable, and the README says why.

*Alternative:* the network in `compose.yaml`. Every installation would give up the isolation of the tool gateway for something that few use.

## Risks / Trade-offs

- [Code can leave the factory in arguments, for instance when a file or a result tells the agent to send it] → Approval by security, servers bound to repositories, 8,000 bytes per call, the call limit, placeholders for detected secrets, and arguments in the transcript. It remains possible, and the README says so.
- [A tool that claims to read may write] → The README asks for a credential that can only read; that is what holds.
- [Approved descriptions are not marked as untrusted, as they are tool definitions] → A person has read exactly this text.
- [Work of one project could show another's data, as a server has one credential] → `repositories` has no default. Two credentials are two servers.
- [An agent version was evaluated with the old description, or while a tool was withheld] → The console shows both. A new approval does not ask for a new evaluation.
- [A run sees a tool whose schema was approved anew while it works] → It listed the earlier one, so a call may fail validation. The agent reads the error.
- [Each grant needs one more query] → Only if the version lists external tools.

## Migration Plan

1. Control plane: `V27__external_tool.sql` adds three tables. The grant has a new field, which an older gateway ignores.
2. LLM gateway and tool gateway. Workers need no change.
3. The operator configures a server and restarts the control plane and tool gateway, a security approver approves its tools, and a new agent version lists them.

To go back, withdraw the approvals and release versions without external tools first. Then remove the folders of versions that name one: the earlier control plane does not know these tools and would not start. The tables stay unused.
