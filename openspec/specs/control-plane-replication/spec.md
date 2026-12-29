# control-plane-replication Specification

## Purpose

Keeps work moving when one of several control planes stops, whether or not it comes back.

## Requirements

### Requirement: The control plane can be replicated

The system SHALL support several control plane replicas of the same release at the same time, and SHALL perform each transition of a work item once in effect, whichever replica handles it.

#### Scenario: Work with two replicas

- **WHEN** work items run while two control plane replicas are up
- **THEN** every work item reaches a final state or waits for a person, and no stage is started twice

#### Scenario: Replicas start together

- **WHEN** two replicas start at the same moment on an empty database
- **THEN** both become ready, and each definition is published once

### Requirement: Workflows of a lost replica are finished

The system SHALL recover the workflows of a replica that does not come back, without an action of a person.

#### Scenario: Replica removed

- **WHEN** a replica is removed for good while it runs a workflow
- **THEN** another replica of the same release completes that workflow

#### Scenario: Slow replica taken for lost

- **WHEN** a workflow is taken over from a replica that is slow but still running
- **THEN** its transition takes effect once

### Requirement: A workflow that no replica can finish is given up

The system SHALL limit how often a workflow is taken over. After the last time it SHALL stop the workflow and list it to operators with the failed transitions, where it can be retried.

#### Scenario: Workflow that never ends

- **WHEN** a workflow was taken over as often as the limit allows and is still open after the time that a transition may take
- **THEN** no replica takes it over again, and operators see it in the list of failed transitions

#### Scenario: Retry

- **WHEN** an operator retries a transition that was given up and its cause is gone
- **THEN** the work item goes on, no run starts twice, and the transition leaves the list

### Requirement: Tool calls survive the loss of a replica

The system SHALL repeat the check of a run and the admission of a tool call with an ID when a control plane is lost while it answers them, and SHALL perform the tool call at most once.

#### Scenario: Replica lost during an admission

- **WHEN** a replica stops before it answers the admission of a tool call and another replica is ready
- **THEN** the agent goes on in the same attempt, and the tool ran at most once

### Requirement: Replicas share the polling of pull requests

The system SHALL let one replica at a time look at the open pull requests, so that the number of requests to the platform does not grow with the number of replicas. When that replica stops, another one SHALL take over without an action of a person.

#### Scenario: Two replicas

- **WHEN** two replicas run and a pull request is open
- **THEN** it is looked at once per polling interval

#### Scenario: The polling replica is lost

- **WHEN** the replica that polls is removed and a review is then written
- **THEN** another replica finds the review
