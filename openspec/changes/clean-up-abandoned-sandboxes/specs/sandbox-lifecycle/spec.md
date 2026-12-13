# Spec Delta

## Purpose

Guarantees that sandboxes do not outlive their use and that finished work is not repeated.

## ADDED Requirements

### Requirement: Exhausted runs leave no sandbox

The system SHALL remove the sandbox of a run when the run fails because all its attempts expired.

#### Scenario: Last attempt expires

- **WHEN** the lease of the last allowed attempt expires
- **THEN** the run fails and its sandbox is removed within one minute

#### Scenario: Execution process is down

- **WHEN** the sandbox cannot be removed at that moment
- **THEN** the run still fails, and the sandbox ends at the latest when its lifetime is over

### Requirement: Collecting changes does not lose the claim

The system SHALL NOT give a run to another worker while the changes of its reported result are being collected.

#### Scenario: Slow collection

- **WHEN** collecting the changes takes longer than the lease
- **THEN** the result is stored and no new attempt starts
