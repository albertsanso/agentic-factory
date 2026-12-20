# sandbox-lifecycle Specification

## Purpose

Guarantees what callers are told about sandboxes and their changes over the life of a sandbox.

## Requirements

### Requirement: A sandbox that has ended is reported as gone

The system SHALL answer a request for the changes of a sandbox that no longer exists with no changes, including when the sandbox ends while they are being collected.

#### Scenario: Ended before the request

- **WHEN** the changes of an ended sandbox are requested
- **THEN** the answer is that there are no changes to collect, and no error is reported

#### Scenario: Ends during collection

- **WHEN** the sandbox ends while its changes are being collected
- **THEN** the answer is the same as for a sandbox that had already ended

#### Scenario: Collection fails in a living sandbox

- **WHEN** collecting fails and the sandbox still exists
- **THEN** the error is reported

### Requirement: Exhausted runs leave no sandbox

The system SHALL fail a run and remove its sandbox when the lease of its last allowed attempt has expired, whether or not a worker asks for work.

#### Scenario: Last attempt expires

- **WHEN** the lease of the last allowed attempt expires
- **THEN** the run fails and its sandbox is removed within one minute

#### Scenario: No worker asks for work

- **WHEN** the lease of the last allowed attempt expires while every worker is gone or busy
- **THEN** the run fails and its sandbox is removed within one minute all the same

#### Scenario: Execution process is down

- **WHEN** the sandbox cannot be removed at that moment
- **THEN** the run still fails, and the sandbox ends at the latest when its lifetime is over

### Requirement: Collecting changes does not lose the claim

The system SHALL NOT give a run to another worker, or fail it for lack of attempts, while the changes of its reported result are being collected and the worker that reported it is running and reaches the control plane.

#### Scenario: Slow collection

- **WHEN** collecting the changes takes longer than the lease
- **THEN** the result is stored and no new attempt starts

#### Scenario: Slow collection on the last attempt

- **WHEN** collecting the changes of the last allowed attempt takes longer than the lease
- **THEN** the result is stored and the run does not fail for lack of attempts

#### Scenario: Worker dies during the collection

- **WHEN** the worker stops while the changes are being collected, and the lease expires before the result is stored
- **THEN** the run is treated like any other whose worker stopped responding

### Requirement: A failed removal of a sandbox is tried again

The system SHALL remove a sandbox that no claim needs any more, also when the sandbox cannot be removed at the first try.

#### Scenario: Execution process is down

- **WHEN** a claim ends while the execution process cannot be reached
- **THEN** its sandbox is removed within one minute after the execution process is back

#### Scenario: Control plane stops before the removal

- **WHEN** the control plane stops after a claim ended and before its sandbox was removed
- **THEN** its sandbox is removed within one minute after the control plane is back

#### Scenario: Sandbox appears after its claim ended

- **WHEN** a claim ends while its sandbox is still being created, and the sandbox is there within two minutes after that
- **THEN** it is removed within three minutes after the claim ended, also when the process that asked for it has stopped
