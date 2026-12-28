# Spec Delta

## ADDED Requirements

### Requirement: A stage can require that end-to-end tests pass

The system SHALL let the exit criteria of a stage require that the end-to-end tests of the repository pass against the running change. It SHALL run the application and the tests itself, in a fresh sandbox apart from those of the agents and from previews. How they start SHALL come from the configuration of the factory. The criterion SHALL NOT be a finding that a person can accept.

#### Scenario: Tests pass

- **WHEN** the application becomes ready with the change and the tests succeed
- **THEN** the criterion is met, and the work goes on

#### Scenario: Agent claims success

- **WHEN** the Tester reports that the end-to-end tests pass, and they fail when the factory runs them
- **THEN** the criterion is not met

#### Scenario: Nothing changed

- **WHEN** the change is empty
- **THEN** the criterion is met without a run

### Requirement: Failed end-to-end tests return to the agents

The system SHALL return the work like for any other unmet criterion when the application does not become ready, or the tests fail or do not end in time, only with the change. The Coder SHALL receive which step failed and the end of its output, marked as output of a machine and limited in size.

#### Scenario: Tests fail

- **WHEN** the tests fail with the change and succeed without it
- **THEN** the criterion is not met, and the Coder receives the end of the output of the tests

#### Scenario: Application does not start

- **WHEN** the application starts without the change and not with it
- **THEN** the criterion is not met, and the Coder receives the end of the output of the application

#### Scenario: Fails without the change too

- **WHEN** the same steps also fail without the change
- **THEN** the work item is blocked with that reason, and no agent runs again

#### Scenario: Credential in the change

- **WHEN** a scan of the same verification finds a credential in the change, also one that a person accepted
- **THEN** the output of the application and the tests is left out, and the result says so

#### Scenario: Not scanned for credentials

- **WHEN** the stage does not require the scan for credentials
- **THEN** the output is left out as well, and the result says why

#### Scenario: No sandbox

- **WHEN** no sandbox can be started for the tests
- **THEN** the check is tried again like others, and is not taken for passed or failed

### Requirement: End-to-end tests need their settings

The system SHALL NOT start when new work follows a workflow that requires end-to-end tests in a repository that does not say how to run them, and SHALL refuse such a workflow for a project with the same reason.

#### Scenario: Start of the factory

- **WHEN** the system starts, the workflow for intents requires end-to-end tests, and a repository has no settings for them
- **THEN** the system does not start, and names the repository

#### Scenario: Project chooses the workflow

- **WHEN** a person chooses such a workflow for a project with such a repository
- **THEN** it is refused, and the answer names the repository
