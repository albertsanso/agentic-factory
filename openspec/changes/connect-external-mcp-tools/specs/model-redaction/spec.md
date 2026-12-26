# Spec Delta

## MODIFIED Requirements

### Requirement: Tool calls receive the real values

The system SHALL replace each placeholder of the conversation in the arguments of the model's tool calls with the value that it stands for, except in calls to external tools, whose arguments SHALL keep their placeholders. It SHALL leave placeholders in the text of answers, and those it does not know, unchanged.

#### Scenario: Editing next to a secret

- **WHEN** the model asks to edit a file and quotes a line with a placeholder
- **THEN** the edit finds the line with the real value, and the file keeps that value

#### Scenario: Writing a whole file

- **WHEN** the model writes a file whose content includes a placeholder that it was sent
- **THEN** the file holds the real value

#### Scenario: Report names a placeholder

- **WHEN** the final answer of an agent contains a placeholder
- **THEN** the report is stored with the placeholder, and the real value does not appear in it

#### Scenario: Placeholder of another run

- **WHEN** a tool call contains a placeholder from the report of an earlier stage
- **THEN** it is passed on unchanged, and no other value takes its place

#### Scenario: Placeholder in an external call

- **WHEN** the model passes a line with a placeholder to a tool of an external server
- **THEN** the server receives the placeholder, and the real value does not leave the factory
