# Spec Delta

## ADDED Requirements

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
