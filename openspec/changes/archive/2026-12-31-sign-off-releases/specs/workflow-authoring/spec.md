# Spec Delta

## ADDED Requirements

### Requirement: Signatures and releases can be edited

The system SHALL let an operator set in a draft which gates and scopes need signatures, and the rules for releases. A draft that drops a signature, an approver of releases, the audit pack or the rules for releases SHALL count as one with less control.

#### Scenario: Signature dropped

- **WHEN** an operator without the approver role `security` publishes a draft based on `regulated@1.0.0` in which a gate needs no signature any more
- **THEN** it is refused, and the gate is named

#### Scenario: Signature added

- **WHEN** an operator adds a signature to a gate of a draft based on `standard@1.2.0`
- **THEN** the draft and its text show it, and it does not count as less control
