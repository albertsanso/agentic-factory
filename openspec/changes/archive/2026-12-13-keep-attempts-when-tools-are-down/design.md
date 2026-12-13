# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- `Agent.perform` opens the tools before the first model call. A `ToolsUnavailableException` makes `RunWorker` return without a report, so the worker claims the next run at once. The abandoned run waits for its lease to expire, and its next claim is a new attempt.
- `RunWorker` renews the lease for as long as `Agent.perform` runs, and interrupts it when the lease is lost.
- Opening the tools needs the tool gateway, and the control plane behind it to resolve the run token. It does not touch the sandbox.

## Goals / Non-Goals

**Goals:**

- A run costs no attempt while its worker waits for the tools before the agent starts.

**Non-Goals:**

- Tools that are lost after the agent has started. That attempt is still used up, because the next one has to start from a fresh sandbox.
- An unreachable LLM gateway, which also uses up attempts. It is outside this change.
- A control plane that is down for longer than a lease. Another worker can then claim the run before the waiting one renews it, which costs an attempt.

## Decisions

### The worker keeps the run and waits for the tools

`Agent.perform` tries to open the tools again until it succeeds, with a delay that starts at `AgentLimits.retryDelay` and doubles up to 30 seconds. Only opening is repeated, not a failed tool call.

The lease is renewed meanwhile, so the run is not handed to anyone else. Each worker slot holds at most one run, so an outage cannot drain the queue. A lost lease or a shutdown interrupts the wait.

The loop must end on an interrupt, also when it arrives while the tools are being opened. `McpToolbox` turns that interrupt into a `ToolsUnavailableException`, which looks like one more failed try; only the thread's interrupt flag, which Reactor keeps, tells them apart. A loop that missed it would wait for ever with a token that has ended.

Alternatives:

- **Check the tool gateway before claiming.** The gateway can go down between the check and the opening, and then the attempt is still used up.
- **Give the claim back without counting it.** This needs a new operation in `RunQueue`, a second counter beside `attempt` (which identifies claims and sandboxes and must keep rising), and a migration. The worker would still need a way to tell when the tools are back.

### The wait has no limit

A limit would have to end in a lost attempt, which the spec forbids. This is a deliberate exception to the rule of `asf-agent-worker-core` that `AgentLimits` bounds every loop: that rule limits the cost of a run, and waiting makes no model calls.

## Risks / Trade-offs

- [A wrong tool gateway address makes a worker hold its runs for ever, where they used to fail after three attempts] → Each failed try is logged as a warning with the run and the cause.
- [One run whose tools cannot be opened, while others can, occupies a worker slot] → No such case is known, as opening does not depend on the run beyond its token, and a token that has ended also ends the lease.
- [Work goes on up to 30 seconds after the tool gateway is back] → Accepted, as it is short compared with a run.
- [A tool gateway that accepts the connection but hangs while it lists the tools holds one try for up to `tool-timeout`, 25 minutes] → Accepted: the lease is renewed meanwhile, so no attempt is lost. A gateway that is killed closes the connection, which ends the try at once.
