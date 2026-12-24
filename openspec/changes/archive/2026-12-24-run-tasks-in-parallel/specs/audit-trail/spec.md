# Spec Delta

## ADDED Requirements

### Requirement: Plans and tasks are part of the trail

The system SHALL record in the journal when a plan is accepted, with the number of its tasks and without their text, and the task of each run. The provenance of a change SHALL name the plan, and for each task the runs that worked on it and what they produced.

#### Scenario: Provenance of planned work

- **WHEN** an auditor asks for the provenance of a change that three tasks made
- **THEN** it names the plan with the run that wrote it, each task with its runs and agent versions, and the runs that resolved conflicts

#### Scenario: No content in the journal

- **WHEN** a plan is accepted
- **THEN** its entry holds no title or description of a task
