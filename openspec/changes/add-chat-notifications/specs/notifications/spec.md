# Spec Delta

## Purpose

Keeps work from waiting because no one knows that a decision is needed.

## ADDED Requirements

### Requirement: People are told when they are needed

The system SHALL notify the responsible people when a gate opens, work is blocked or a budget is used up.

#### Scenario: No reaction

- **WHEN** a gate stays open longer than its time limit
- **THEN** a reminder goes to the deputy or the team

### Requirement: Decisions in chat are verified

The system SHALL apply the same identity and approval rules in chat as in the API.

#### Scenario: Unknown person

- **WHEN** a person who is not an approver presses the approve button
- **THEN** the decision is rejected

### Requirement: Messages reveal little

The system SHALL NOT include source code or secrets in messages.

#### Scenario: Gate message

- **WHEN** a gate message is sent
- **THEN** it contains a summary and a link
