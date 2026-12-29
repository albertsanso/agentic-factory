# event-delivery Specification

## Purpose

Keeps domain events flowing when single events cannot be handled, and keeps the event store at a bounded size.

## Requirements

### Requirement: Failing events do not block others

The system SHALL keep delivering new events regardless of how many older events fail.

#### Scenario: Many failing events

- **WHEN** more events than one delivery batch fail on every attempt
- **THEN** a newly recorded event is still delivered

### Requirement: Retries wait longer each time

The system SHALL wait before it retries a failed event, and SHALL increase the wait with each failure up to a maximum.

#### Scenario: Event fails again

- **WHEN** an event fails for the second time in a row
- **THEN** it is retried no earlier than after a longer wait than the one after its first failure

#### Scenario: Cause disappears

- **WHEN** an event failed and its handler works again before the attempts are used up
- **THEN** the event is delivered without any action by an operator

### Requirement: Repeated failures are set aside

The system SHALL stop retrying an event after a configured number of attempts and keep it with its last error until an operator decides.

#### Scenario: Attempts used up

- **WHEN** an event fails on its last allowed attempt
- **THEN** it is marked as failed with its error and is no longer retried

#### Scenario: Replay

- **WHEN** an operator replays a failed event
- **THEN** it is delivered again with the same event ID

#### Scenario: Replay fails too

- **WHEN** a replayed event fails again as many times as the limit allows
- **THEN** it is set aside again with its latest error

#### Scenario: Replay of an event that is not set aside

- **WHEN** an operator replays an event that is pending, delivered or unknown
- **THEN** the request is refused and nothing is delivered because of it

### Requirement: Operators can see failed events

The system SHALL list the events that were set aside, each with its ID, type, content, time of failure, number of attempts and last error.

#### Scenario: Event was set aside

- **WHEN** an operator lists the failed events after an event used up its attempts
- **THEN** the list contains that event with its last error

#### Scenario: Event is only waiting for a retry

- **WHEN** an event failed but has attempts left
- **THEN** the list does not contain it

### Requirement: Delivered events expire

The system SHALL remove delivered events after a configured retention period, counted from their delivery, and SHALL NOT remove undelivered ones.

#### Scenario: Retention passes

- **WHEN** an event was delivered longer ago than the retention period
- **THEN** it is removed

#### Scenario: Undelivered event

- **WHEN** an event that is pending or set aside is older than the retention period
- **THEN** it is kept

### Requirement: Failed transitions can be retried

The system SHALL keep a transition whose workflow ended in an error, SHALL list it to operators with its work item and its error, and SHALL let an operator run it again.

#### Scenario: Transition fails after its event was delivered

- **WHEN** the workflow of a transition ends in an error
- **THEN** operators see it in the list of failed transitions, and the work item stays as it was

#### Scenario: Retry

- **WHEN** an operator retries a failed transition and its cause is gone
- **THEN** the work item goes on, no run starts twice, and the transition leaves the list

#### Scenario: Retry of a transition that has not failed

- **WHEN** an operator retries a transition that succeeded, is running, was retried or is unknown
- **THEN** the request is refused and nothing runs because of it

### Requirement: Unknown events are left for a process that knows them

The system SHALL NOT record an event as delivered by a process whose release does not know the type of the event, and SHALL keep it until a process that knows it delivers it. Such an event SHALL NOT use up attempts or delay other events, and the log SHALL name the types that wait.

#### Scenario: Two releases side by side

- **WHEN** a replica of a new release records an event of a type that a replica of the old release does not know
- **THEN** the old replica leaves the event alone and a replica of the new release delivers it

#### Scenario: Many unknown events

- **WHEN** more unknown events than one delivery batch are due
- **THEN** a newly recorded event of a known type is still delivered

#### Scenario: Known event without a subscriber

- **WHEN** an event is due that the release knows and nothing subscribes to
- **THEN** it is recorded as delivered and is not retried

#### Scenario: Type that a release removed

- **WHEN** an event is due whose type an earlier release had and this release declares as retired
- **THEN** it is recorded as delivered and is not retried
