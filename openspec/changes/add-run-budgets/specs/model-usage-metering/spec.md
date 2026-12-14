# Spec Delta

## MODIFIED Requirements

### Requirement: Metering does not interrupt work

The system SHALL pass an answer to the agent without waiting for its usage to be recorded, and SHALL record each call once, however often it is reported.

#### Scenario: Usage cannot be stored

- **WHEN** the control plane is unreachable while an agent works
- **THEN** the agent keeps working within the budget that was left, and the usage is recorded when the control plane is back

#### Scenario: Usage reported twice

- **WHEN** the gateway reports a call again because it got no confirmation
- **THEN** the call is counted once

#### Scenario: Run has ended

- **WHEN** usage arrives for a run that has ended or was cancelled
- **THEN** it is recorded for that run
