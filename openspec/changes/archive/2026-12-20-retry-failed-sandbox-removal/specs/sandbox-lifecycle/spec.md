# Spec Delta

## ADDED Requirements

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
