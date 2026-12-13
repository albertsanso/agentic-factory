# sandbox-commands Specification

## Purpose

Defines how commands and their text reach a sandbox, so that what runs there is exactly what the agent asked for.

## Requirements

### Requirement: Command text reaches the sandbox unchanged

The system SHALL pass the arguments, file paths and input of a command to the sandbox unchanged, including characters outside ASCII.

#### Scenario: Non-ASCII text in a command

- **WHEN** a command contains `ünï` in its script
- **THEN** the sandbox receives the same characters, and its output contains them

#### Scenario: Non-ASCII file name

- **WHEN** an agent writes a file whose name contains characters outside ASCII and then reads it by that name
- **THEN** the file exists under exactly that name, and no other file is changed

### Requirement: Execution does not start if it would change text

The execution process SHALL refuse to start when its environment would change characters of a command, and SHALL tell the operator how to correct the environment.

#### Scenario: No UTF-8 locale

- **WHEN** the execution process is started without a UTF-8 locale
- **THEN** it exits with an error that names the missing UTF-8 locale and how to set it, and serves no requests

#### Scenario: UTF-8 locale

- **WHEN** the execution process is started with a UTF-8 locale
- **THEN** it starts and accepts requests
