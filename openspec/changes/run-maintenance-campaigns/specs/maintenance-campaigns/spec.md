# Spec Delta

## Purpose

Completes fleet-wide maintenance with one request and one overview.

## ADDED Requirements

### Requirement: Campaigns cover all targets

The system SHALL find the affected repositories, open one pull request in each and report the state of all.

#### Scenario: Repository blocked

- **WHEN** the change fails in one repository
- **THEN** the others continue and the campaign shows the one that needs help

### Requirement: Campaigns start small

The system SHALL finish a pilot group before the remaining repositories start.

#### Scenario: Pilot fails

- **WHEN** the failure rate of the pilot exceeds its limit
- **THEN** the campaign stops and no further repository is touched

### Requirement: Campaigns respect capacity

The system SHALL limit the open pull requests per team.

#### Scenario: Team at its limit

- **WHEN** a team has reached its limit
- **THEN** its next repositories wait
