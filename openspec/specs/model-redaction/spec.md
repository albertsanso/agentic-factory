# model-redaction Specification

## Purpose

Keeps credentials and configured kinds of personal data from reaching model providers, while agents can still work on the files that hold them.

## Requirements

### Requirement: Secrets are not sent to models

The system SHALL replace each secret it detects in a prompt or tool result with a placeholder before the request leaves the factory. It SHALL detect the known formats of common access keys and tokens, private key blocks, passwords in URLs, and values assigned to names that denote a credential.

#### Scenario: Key in a file

- **WHEN** an agent reads a file that contains an access key
- **THEN** the provider receives a placeholder that names the kind of secret instead of the key

#### Scenario: Secret in an intent

- **WHEN** the instructions of a task contain a secret
- **THEN** the provider receives a placeholder instead of the secret

#### Scenario: Value that only looks random

- **WHEN** a tool result contains a Git hash, a UUID or the checksum of a lockfile, not assigned to the name of a credential
- **THEN** it is sent unchanged

#### Scenario: Reference to a credential

- **WHEN** a file assigns a variable reference, such as `${DB_PASSWORD}`, to the name of a credential
- **THEN** it is sent unchanged

### Requirement: Personal data is redacted by configured kind

The system SHALL replace personal data of the kinds that the operator switched on: email addresses, IBANs and payment card numbers. All kinds SHALL be off by default.

#### Scenario: Kind switched on

- **WHEN** payment card numbers are switched on and a tool result contains a valid one
- **THEN** the provider receives a placeholder instead of the number

#### Scenario: Wrong check digit

- **WHEN** IBANs and payment card numbers are switched on and a number has the form of one, but its check digits are wrong
- **THEN** it is sent unchanged

#### Scenario: Default configuration

- **WHEN** no kind is configured
- **THEN** personal data is sent unchanged, and secrets are still redacted

#### Scenario: Unknown kind

- **WHEN** the configuration names a kind that does not exist
- **THEN** the gateway refuses to start and names the kind

### Requirement: Redaction is stable

The system SHALL use one placeholder for the same value within a conversation, from the prompt or tool result in which the value is first detected. It SHALL NOT change how an earlier turn was sent.

#### Scenario: Value seen twice

- **WHEN** the same secret occurs in two tool results of a run
- **THEN** both are sent with the same placeholder

#### Scenario: Value recognised late

- **WHEN** a value was sent because nothing marked it as a secret, and a later tool result shows that it is one
- **THEN** it is replaced from that tool result on, and the earlier turns are sent as before

#### Scenario: Gateway restarts

- **WHEN** the gateway restarts with the same configuration in the middle of a run
- **THEN** the earlier turns of the run are sent with the same placeholders as before

#### Scenario: Two runs

- **WHEN** two runs of a work item each redact a value
- **THEN** their placeholders differ, so that one quoted in a report cannot stand for a value of the next run

### Requirement: Answers of the model are sent back unchanged

The system SHALL send earlier answers of the model back exactly as the provider gave them, without looking for secrets in them.

#### Scenario: Model wrote a secret itself

- **WHEN** the model wrote a value that looks like a secret in an earlier answer
- **THEN** that answer is sent back unchanged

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

### Requirement: Nothing is sent unredacted

The system SHALL refuse a model call whose content cannot be redacted, and SHALL NOT send it. The reason SHALL NOT contain any of the content.

#### Scenario: Redaction fails

- **WHEN** redaction of a request fails
- **THEN** the provider receives nothing, and the run fails with a reason that names redaction

### Requirement: Redactions are recorded

The system SHALL record the run, the kind and the place of each redaction in a model call that the provider answered. The place is the task prompt or the tool call whose result held the value. The system SHALL NOT record or log the value.

#### Scenario: Secret in a tool result

- **WHEN** a secret is redacted from the result of a tool call
- **THEN** a record names the run, the kind of secret and the tool call, and neither the record nor a log line holds the secret

#### Scenario: Conversation is sent again

- **WHEN** later calls of the run repeat the turn with the secret
- **THEN** there is still one record for that kind and place
