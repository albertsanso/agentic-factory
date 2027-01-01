# Spec Delta

## Purpose

Shortens the time between an alert and an informed decision by the person on call.

## ADDED Requirements

### Requirement: Alerts are received

The system SHALL accept alerts from callers with the role of a monitor, which can do nothing else, and SHALL open one incident for each alert that has none open.

#### Scenario: Alert repeats

- **WHEN** an alert arrives again while its incident is open
- **THEN** it is added to that incident, and no second analysis starts

#### Scenario: Unknown repository

- **WHEN** an alert names no configured repository
- **THEN** it is refused with the reason

#### Scenario: Alert storm

- **WHEN** a repository already has as many analyses as are allowed
- **THEN** further incidents are recorded and shown without an analysis

### Requirement: Alerts are analysed

The system SHALL report the probable cause, the affected services and recent changes for an incident. The analysis SHALL NOT change the repository.

#### Scenario: Uncertain cause

- **WHEN** the evidence does not point to one cause
- **THEN** the report says so and lists the candidates

#### Scenario: Analysis fails

- **WHEN** the analysis cannot be made
- **THEN** the incident stays open with its alerts and recent changes, and says why there is no report

### Requirement: Runbooks are approved

The system SHALL offer actions only from runbook versions that a person with the approver role security approved as they are.

#### Scenario: Version not approved

- **WHEN** a new version of a runbook is published
- **THEN** the approved earlier one still counts until the new one is approved

### Requirement: Actions need an approved runbook

The system SHALL act on production only through actions of an approved runbook and after the person on call agrees.

#### Scenario: Action not in a runbook

- **WHEN** an agent names another action or command
- **THEN** it is refused and recorded

#### Scenario: Words of an alert

- **WHEN** an alert or a report holds text that could be an input
- **THEN** no input of an action takes it

#### Scenario: Regression with a rollback

- **WHEN** a deployment check reports a regression and the runbook has a rollback
- **THEN** the rollback is proposed, also if the analysis fails

### Requirement: An action runs once

The system SHALL start an approved action once, and SHALL NOT repeat it by itself when its outcome is not known.

#### Scenario: Answer lost

- **WHEN** the system stops while it starts an action
- **THEN** the outcome is shown as unknown, people are told, and it is not started again

### Requirement: Recovery is checked

The system SHALL compare the signals after an action with those before the incident and say whether they recovered.

#### Scenario: Still broken

- **WHEN** a signal is still worse after a rollback
- **THEN** the incident says that it did not recover, and stays open

### Requirement: Hotfixes are ordinary work

The system SHALL let the person on call start work from an incident, with every stage, check and gate of any other work.

#### Scenario: Hotfix started

- **WHEN** a person starts a hotfix from a report
- **THEN** work is created in their name with the report as data, and its gates are not reduced

### Requirement: Incidents respect project access

The system SHALL answer everything about the incidents of a project to people without access to it as if they did not exist.

#### Scenario: Outsider

- **WHEN** a person who is no member of the project asks for its incident
- **THEN** the answer is that for an incident that does not exist
