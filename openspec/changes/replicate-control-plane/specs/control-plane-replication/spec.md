# Spec Delta

## Purpose

Keeps work moving when one of several control planes stops, whether or not it comes back.

## ADDED Requirements

### Requirement: The control plane can be replicated

The system SHALL support several control plane replicas at the same time, and SHALL perform each transition of a work item once in effect, whichever replica handles it.

#### Scenario: Work with two replicas

- **WHEN** work items run while two control plane replicas are up
- **THEN** every work item reaches a final state and no stage is started twice

### Requirement: Workflows of a lost replica are finished

The system SHALL recover the workflows of a replica that does not come back, without an action of a person.

#### Scenario: Replica removed

- **WHEN** a replica is removed for good while it runs a workflow
- **THEN** another replica of the same release completes that workflow

#### Scenario: Slow replica taken for lost

- **WHEN** a workflow is taken over from a replica that is slow but still running
- **THEN** its transition takes effect once
