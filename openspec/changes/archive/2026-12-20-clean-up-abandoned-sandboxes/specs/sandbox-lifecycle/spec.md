# Spec Delta

## ADDED Requirements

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
