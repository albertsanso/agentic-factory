# change-verification Specification

## Purpose

Finds defects, vulnerabilities and weakened tests before a person is asked to approve.

## Requirements

### Requirement: Changes are reviewed independently

The system SHALL have every change that follows the shipped workflow reviewed by a Reviewer and a Security agent that did not write it and cannot modify it.

#### Scenario: Finding

- **WHEN** the Reviewer finds a defect
- **THEN** the finding states location, severity and consequence, and goes to the Coder

#### Scenario: Reviewer edits a file

- **WHEN** the Reviewer changes, adds or deletes files in its sandbox
- **THEN** the change of the work item stays byte for byte what the Tester left

#### Scenario: Corrected after a review

- **WHEN** the Coder corrects a finding of the Security agent
- **THEN** the tests, the checks, the review and the security review run again on the new change

### Requirement: Severe findings block

The system SHALL NOT let a change continue while it has an open security finding of high severity. It SHALL decide this from the findings, whatever the verdict of the agent that reports them.

#### Scenario: Secret in the change

- **WHEN** a scan finds a credential in the change
- **THEN** the change does not continue and no pull request is opened

#### Scenario: Agent passes a severe finding

- **WHEN** the Security agent reports a finding of high severity but says that its stage is done
- **THEN** the work returns to the Coder with the finding

#### Scenario: Finding from before the change

- **WHEN** a scan finds a problem in a line that the change did not add
- **THEN** it does not hold the change

### Requirement: The factory runs the checks itself

The system SHALL scan every change for credentials, unsafe code and vulnerable dependencies, in a sandbox apart from those of the agents and without the help of an agent. The content of the change SHALL NOT be able to switch off or configure a scan.

#### Scenario: Suppression in the change

- **WHEN** a change adds a credential together with a comment or an ignore file that tells the scanner to skip it
- **THEN** the credential is still found

#### Scenario: Credential is not repeated

- **WHEN** a scan finds a credential
- **THEN** its value is in no finding, prompt, event, log, gate or pull request

#### Scenario: Later agents

- **WHEN** the checks have findings that do not hold the change
- **THEN** the Reviewer and the Security agent get them

### Requirement: Checks that did not run are not passed

The system SHALL treat a check that could not run or whose result cannot be read as neither passed nor failed. It SHALL retry temporary failures a limited number of times, and then block the work item with a reason that names the check.

#### Scenario: Scanner fails

- **WHEN** one of the scanners ends with an error on every attempt
- **THEN** the work item is blocked and names that scanner, and the Coder does not run

#### Scenario: Control plane restarts

- **WHEN** the control plane is restarted while a change is checked
- **THEN** the check runs again and the work goes on once

#### Scenario: Cancel during a check

- **WHEN** a person cancels a work item while its change is checked
- **THEN** the work item stays cancelled, whatever the result

### Requirement: Weakened tests are flagged

The system SHALL flag removed or disabled tests, removed assertions and, for a repository that defines how coverage is measured, lower coverage. It SHALL compare with the state before the change and with what the previous round of the stage left.

#### Scenario: Deleted test

- **WHEN** a change deletes a failing test
- **THEN** a finding is raised even if the build is green

#### Scenario: Test of the Tester deleted

- **WHEN** the Coder deletes in a rework round a test that the Tester added in this work item
- **THEN** a finding is raised

#### Scenario: Moved test

- **WHEN** a change moves a test to another file without changing its lines
- **THEN** no finding is raised for it

### Requirement: New dependencies are flagged

The system SHALL flag every new dependency with its source and licence. What cannot be determined SHALL be shown as unknown.

#### Scenario: Unknown package

- **WHEN** a change adds a package that is not from an allowed registry
- **THEN** a finding of high severity is raised

#### Scenario: Source cannot be determined

- **WHEN** a change adds a package in an ecosystem whose sources the system cannot read
- **THEN** a finding of medium severity says that the source is unknown

#### Scenario: Known vulnerability

- **WHEN** a change adds or updates a package to a version with a known vulnerability of high severity
- **THEN** a finding of high severity names the package and the vulnerability

#### Scenario: Names of packages stay inside

- **WHEN** no destination is configured for the scanner
- **THEN** a scan sends nothing over the network, and licences that the change does not state are unknown

### Requirement: Exit criteria hold a stage

The system SHALL finish a stage only when the exit criteria of its workflow definition are met, such as a minimum test coverage of the changed files.

#### Scenario: Coverage too low

- **WHEN** the coverage of the changed files is below the minimum
- **THEN** verification has failed, and the result names the measured and the required value

#### Scenario: Claimed coverage

- **WHEN** the Tester reports a coverage above the minimum, and the measured one is below it
- **THEN** verification has failed

#### Scenario: Coverage cannot be measured

- **WHEN** the system starts, the workflow for new work requires a minimum coverage, and a repository does not define how to measure it
- **THEN** the system does not start, and names the repository

### Requirement: False positives can be accepted

The system SHALL let a person who holds the approver role `security` in the project of the work, who did not request the work, accept a finding of a scan for one work item with a reason. An accepted finding SHALL no longer hold the change, and SHALL stay visible with the person and the reason. The acceptance SHALL be recorded in the audit journal.

#### Scenario: Accepted

- **WHEN** a work item is blocked by a finding of a scan, a person with the role accepts it, and the work item is retried
- **THEN** the change continues, and the gate shows the finding with the person and the reason

#### Scenario: Requester accepts

- **WHEN** the person who requested the work accepts a finding, also with the role
- **THEN** it is rejected and the finding stays open

#### Scenario: Other value

- **WHEN** a finding was accepted and a later round changes the line that it is about
- **THEN** the acceptance does not count for the new line

#### Scenario: Without a reason

- **WHEN** a person accepts a finding without a reason
- **THEN** it is rejected

#### Scenario: Security approver of another project

- **WHEN** a person who has the approver role `security` accepts a finding in a project that does not assign it to them
- **THEN** it is refused, and the finding still holds the change

### Requirement: Results of verification are visible

The system SHALL show for each work item the result of each verification: the criteria with required and measured values, the findings, and the date of the vulnerability data.

#### Scenario: Look up why work returned

- **WHEN** a person asks for the verifications of a work item that returned because of a scan
- **THEN** they see the scan, the rule, the location and the severity

#### Scenario: Old vulnerability data

- **WHEN** the vulnerability data is older than the configured age
- **THEN** each verification that uses it has a finding of medium severity that says so

### Requirement: Invalid quality rules are rejected

The system SHALL NOT start without valid quality rules, and SHALL name the file and the problem.

#### Scenario: Wrong pattern

- **WHEN** a rule for tests has an unknown setting or an invalid pattern
- **THEN** the system does not start and names the file and the rule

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
