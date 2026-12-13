# Spec Delta

## Purpose

Shortens the time between an alert and an informed decision by the person on call.

## ADDED Requirements

### Requirement: Alerts are analysed

The system SHALL report the probable cause, the affected services and recent changes for an alert.

#### Scenario: Uncertain cause

- **WHEN** the evidence does not point to one cause
- **THEN** the report says so and lists the candidates

### Requirement: Actions need an approved runbook

The system SHALL act on production only through actions of an approved runbook and after the person on call agrees.

#### Scenario: Action not in a runbook

- **WHEN** an agent wants to run another command
- **THEN** it is refused and recorded
