# Spec Delta

## Purpose

Makes the factory usable for people who do not work with its API.

## ADDED Requirements

### Requirement: Progress is visible

The portal SHALL show the stages, reports, changes and cost of a work item that the user may see.

#### Scenario: Running work item

- **WHEN** a stage finishes while the page is open
- **THEN** the page shows the result without being reloaded

### Requirement: Decisions are informed

The portal SHALL show the change, findings and risk tier next to the decision at a gate.

#### Scenario: Review

- **WHEN** an approver opens a gate
- **THEN** the difference to the target branch and all open findings are visible before the decision

### Requirement: Agent content is displayed safely

The portal SHALL display content written by agents without executing it.

#### Scenario: Script in a report

- **WHEN** a report contains a script
- **THEN** it is shown as text
