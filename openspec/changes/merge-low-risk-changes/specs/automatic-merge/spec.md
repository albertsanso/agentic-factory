# Spec Delta

## Purpose

Frees reviewers from routine changes while limiting what can go wrong.

## ADDED Requirements

### Requirement: Only low-risk changes merge alone

The system SHALL merge without a person only changes of the tiers that the project allows, never above tier 1.

#### Scenario: Tier rises

- **WHEN** a change reaches tier 2 after an update
- **THEN** it waits for a person

### Requirement: Automatic merging can be stopped

The system SHALL stop all automatic merging within one minute when an authorised person asks for it.

#### Scenario: Emergency stop

- **WHEN** the stop is activated
- **THEN** no further change is merged without a person until it is lifted

### Requirement: Merged changes are sampled

The system SHALL select a configured share of the merged changes for review by a person.

#### Scenario: Defect in a sample

- **WHEN** the review finds a defect
- **THEN** the defect counts against the agent version that wrote the change
