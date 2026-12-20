# Design

## Context

See [proposal.md](proposal.md) for the motivation.

- A claim ends in four handlers: `claim` (a replaced attempt), `failexhaustedruns`, `finish` and `cancel`. Each stores the change of the run first and then calls `SandboxCleaner.destroy`, which tries once and logs a failure. `finish` does not call it if no workspace was opened.
- Nothing stored says which sandboxes still have to go. After a restart nobody knows.
- Removing a sandbox that does not exist succeeds. Once a sandbox has expired, its removal therefore succeeds too.
- The client of the execution process waits 5 seconds for a connection and 5 minutes for an answer.
- A sandbox can appear after its claim ended, when the tool gateway was creating it at that moment. The tool gateway then destroys it (`Workspace`), also with one try, and not at all if it stops first.

## Goals / Non-Goals

**Goals:**

- What has to be removed is stored in the transaction that ends the claim, so neither a failure nor a restart loses it.
- A removal that hangs delays neither other removals nor the delivery of events.

**Non-Goals:**

- Changing when the handlers try first. They still do so at once, and a slow removal of a replaced attempt still uses up part of the new lease.
- Finding sandboxes that no record names, by listing containers. Sandboxes of claims that ended before this change is deployed expire as before.

## Decisions

### The run says that an attempt ended, and the repository stores the removal

`Run` records `AttemptEndedEvent` (run, attempt) in `claim` if it replaces an attempt, when it ends, and in `cancel` if it was claimed. `RunRepositoryJpa` turns this event into a row of the new table `agent_execution.sandbox_removal` (run, attempt, when it was recorded, when it is due), in the same transaction. It does not go to the outbox, and no other context sees it.

All four ways to end a claim are covered in one place, also the attempt without an opened workspace, whose sandbox may exist all the same.

*Alternatives:*

- An outbox event with a subscription that removes the sandbox. The outbox retries already, but its delay grows to 5 minutes, which breaks the one minute of the spec, it sets an event aside after about an hour, and a removal that hangs would hold up the relay.
- Retrying in memory. It does not survive a restart.

### A sweep removes what is due

`RemoveSandboxesCommand` (package `application.removesandboxes`) takes one due row at a time, removes its sandbox, and goes on until no row is due or a removal fails. `SandboxRemovalSweep` in the control plane pushes it every `asf.sandbox-removals.sweep-interval`, 15 seconds by default, at a fixed rate for the same reason as `ExhaustedRunSweep`. Zero or less stops the start.

- Taking a row moves its due time 30 seconds ahead, in a short transaction with `for update skip locked`. No transaction is open during the removal. Overlapping sweeps take different rows, and a row whose removal fails or hangs is due again by itself.
- A new row is due after 30 seconds too, which leaves the first try to the handler.
- 30 seconds and one interval make 45 seconds, within the minute of the spec.
- Ending the sweep at the first failure avoids a wait for every row while the execution process is down. Rows are taken in the order in which they are due, so one that always fails does not hold up the others.

There is no limit on tries: when the sandbox has expired, its removal succeeds as soon as the execution process works.

The port `SandboxRemovalRepository` has the two operations, taking the next due row and noting a successful removal. `SandboxCleaner` notes it for the handlers and the sweep alike. Times come from the clock of the database, as `requested_at` does.

### The last removal comes two minutes after the claim ended

A removal that succeeds earlier than two minutes after the row was recorded does not delete the row, but makes it due at that time. The removal after that deletes it. This also catches a sandbox that was still being created when its claim ended, if the tool gateway fails to destroy it. It costs one more request per attempt, which is cheap when there is nothing to remove.

*Alternative:* a row when the tool gateway is refused an opened workspace. It does not help when the tool gateway stops before it asks.

## Risks / Trade-offs

- [Creating a sandbox can take longer than two minutes, such as when the image is downloaded first] → If the tool gateway also fails to destroy it, it expires. Two faults and a slow start have to coincide.
- [Several sweeps can wait for an execution process that accepts connections but does not answer] → At most 20 at a time, one per interval for 5 minutes, each on a virtual thread and without a database connection.
- [A sandbox that can never be removed is tried for ever] → One request and one warning each time it is tried; the row shows which one it is.
- [Tests that compare the requested removals exactly see repeated ones] → They check that the sandbox was removed, not how often.

## Migration Plan

`V12__sandbox_removal.sql` adds the table. No change to the API between processes or to workflow steps, so `dbos.application.version` stays. Only the control plane has to be updated. An older release ignores the table, so going back is safe; its rows are then taken up by the next update.
