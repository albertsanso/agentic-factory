# test-generation Specification

## Purpose

Improves the safety net of a module without changing its behaviour.

## Requirements

### Requirement: Tests are requested through the API

The system SHALL let a requester or operator request tests by naming a configured repository and a path in it, with optional notes. It SHALL create a work item for each accepted request, and SHALL start no such work without a request.

#### Scenario: Requested

- **WHEN** a requester asks for tests for a path of a repository that says how its coverage is measured
- **THEN** a work item is created and returned, and it follows the workflow for tests

#### Scenario: Caller without a role

- **WHEN** a caller who is neither requester nor operator requests tests
- **THEN** the request is refused and no work item is created

### Requirement: Requests that cannot be served are refused

The system SHALL refuse a request for tests, with the reason and without creating a work item, if the repository is not configured or does not say how its coverage is measured, if the path is not a relative path inside the repository, or if no workflow for tests is available.

#### Scenario: Coverage cannot be measured

- **WHEN** tests are requested for a configured repository without settings for coverage
- **THEN** the request is refused, and the reason names the repository and the missing setting

#### Scenario: Path outside the repository

- **WHEN** the path is absolute or contains `..`
- **THEN** the request is refused with that reason

#### Scenario: Path that does not exist

- **WHEN** the path is well formed but the repository does not have it
- **THEN** the request is accepted, and the work item is blocked with that reason once an agent has looked

### Requirement: Coverage work changes tests only

The system SHALL deliver a change for a request for tests only if the agents changed nothing but test code and the coverage of the repository rose. It SHALL establish both itself, whatever the agents report. No person SHALL be able to accept a change of product code in such work.

#### Scenario: Product code changed

- **WHEN** the agent changes a file that is not test code, a build file included
- **THEN** the change is not delivered, and the agent runs again with the names of these files

#### Scenario: Rounds used up

- **WHEN** the change still touches product code, or still adds no coverage, after the last allowed round
- **THEN** the work item is blocked with the reason, and no pull request is opened

#### Scenario: Commit of a person

- **WHEN** a person pushes a change of product code to the branch of the pull request, and a review then requests changes
- **THEN** the change of the person does not hold the work, and a change of product code by the agent still does

### Requirement: Tests are judged by a second agent

The system SHALL have the tests judged by an agent that did not write them and cannot change them. Tests that check nothing of substance SHALL return to the agent that wrote them.

#### Scenario: Test without a meaningful assertion

- **WHEN** a new test runs code but would pass whatever that code does
- **THEN** the second agent reports it, and the first one runs again with the finding

### Requirement: Defects are reported and not repaired

The system SHALL report each defect that new tests show in the product code, with its location, its consequence and how to show it. It SHALL deliver the other tests, and SHALL NOT deliver a test that fails, or is switched off, because of the defect.

#### Scenario: Defect found

- **WHEN** a new test shows a defect in the product code
- **THEN** the defect is reported in the pull request, the product code is unchanged, and the pull request holds the tests that pass

#### Scenario: Only a defect found

- **WHEN** the agent finds a defect and leaves no test that passes
- **THEN** the work item is done without a pull request, and the defect can be read in the reports of the work item

### Requirement: The gain is reported

The system SHALL show the measured coverage of the repository before and after the change, in covered lines and in percent, in the pull request and with the results of verification.

#### Scenario: Coverage raised

- **WHEN** new tests raise the coverage and the pull request is opened
- **THEN** its description shows the coverage before and after, as the factory measured them

### Requirement: Reports of the agents can be read

The system SHALL show the latest report of each stage of a work item to everyone who may read the work item, marked as written by an agent, with its findings.

#### Scenario: Work without a pull request

- **WHEN** a person asks for the reports of a finished work item that opened no pull request
- **THEN** they get the latest report of each stage, with the role that wrote it and its findings

#### Scenario: Nothing reported yet

- **WHEN** a person asks for the reports of a work item before any stage has finished
- **THEN** the list is empty
