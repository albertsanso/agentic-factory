# Spec Delta

## ADDED Requirements

### Requirement: A stage can require that only tests changed

The system SHALL let the exit criteria of a stage require that the change touches test code only. Which files are test code SHALL come from the configuration of the factory and never from the repository. A symbolic link or a submodule SHALL NOT count as test code. The criterion SHALL NOT be a finding that a person can accept.

#### Scenario: Other file changed

- **WHEN** a change adds, edits or deletes a file that is not test code
- **THEN** the criterion is not met, and the result names the file

#### Scenario: File moved out of the product code

- **WHEN** a change moves a file from product code to test code
- **THEN** the criterion is not met

#### Scenario: Test data

- **WHEN** a change adds a file that the configuration names as test code, such as one under `src/test/resources`
- **THEN** the criterion is met

### Requirement: A stage can require a gain in coverage

The system SHALL let the exit criteria of a stage require that the total line coverage of the repository is higher with the change than without it. The result SHALL show both values, whether or not the criterion is met.

#### Scenario: No gain

- **WHEN** a change adds tests that run no line that was not run before
- **THEN** the criterion is not met, and the result shows the same coverage before and after

#### Scenario: Nothing changed

- **WHEN** the change is empty
- **THEN** the criterion is met, as there is nothing to deliver

#### Scenario: Build fails with the change

- **WHEN** the build that measures the coverage succeeds without the change, and fails or does not end in time with it
- **THEN** the criterion is not met, and the work returns like for any other unmet criterion

#### Scenario: Build fails without the change

- **WHEN** the build that measures the coverage fails without the change
- **THEN** the work item is blocked with that reason, and no agent runs again

#### Scenario: Coverage cannot be measured

- **WHEN** the system starts, the workflow for intents requires a gain in coverage, and a repository does not define how to measure it
- **THEN** the system does not start, and names the repository
