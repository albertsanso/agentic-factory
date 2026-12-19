# Spec Delta

## ADDED Requirements

### Requirement: Usage names what was redacted

The system SHALL report, with the usage of a model call, the kind and place of each redaction in the turns that are new since the last answer of the model. The report SHALL NOT contain redacted values.

#### Scenario: Call with a redaction

- **WHEN** the provider answers a call in which a new tool result held a secret
- **THEN** the report of that call names the kind of secret and the tool call

#### Scenario: Call without a redaction

- **WHEN** nothing was redacted from the new turns
- **THEN** the report of the call names no redactions

#### Scenario: Report from an older gateway

- **WHEN** a report says nothing about redactions
- **THEN** the usage is recorded as before, without redactions
