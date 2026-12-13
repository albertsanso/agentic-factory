# Spec Delta

## Purpose

Keeps domain events flowing when single events cannot be handled, and keeps the event store at a bounded size.

## ADDED Requirements

### Requirement: Failing events do not block others

The system SHALL keep delivering new events regardless of how many older events fail.

#### Scenario: Many failing events

- **WHEN** more events than one delivery batch fail on every attempt
- **THEN** a newly recorded event is still delivered

### Requirement: Repeated failures are set aside

The system SHALL stop retrying an event after a configured number of attempts and keep it with its last error until an operator decides.

#### Scenario: Attempts used up

- **WHEN** an event fails on its last allowed attempt
- **THEN** it is marked as failed with its error and is no longer retried

#### Scenario: Replay

- **WHEN** an operator replays a failed event
- **THEN** it is delivered again with the same event ID

### Requirement: Delivered events expire

The system SHALL remove delivered events after a configured retention period, and SHALL NOT remove undelivered ones.

#### Scenario: Retention passes

- **WHEN** a delivered event is older than the retention period
- **THEN** it is removed

#### Scenario: Undelivered event

- **WHEN** an undelivered event is older than the retention period
- **THEN** it is kept
