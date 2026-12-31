# Spec Delta

## Purpose

Keeps the factory from doing the same work twice when several people ask for the same result.

## ADDED Requirements

### Requirement: Duplicates are detected

The system SHALL point out, on request and before an intent is submitted, open changes of its repository whose words say that they ask for the same result. It SHALL compare neither work that is done or cancelled, nor reviews, diagnoses and requests for tests, and checking SHALL create nothing.

#### Scenario: Same request twice

- **WHEN** a person submits in the portal an intent that repeats an open work item
- **THEN** that work item is shown before anything is created, and the person can open it or continue with a new one

#### Scenario: Joining

- **WHEN** the person opens the existing work item instead
- **THEN** no work item is created, and its requester stays the only one

#### Scenario: Ended work

- **WHEN** an intent repeats a work item that is done or cancelled
- **THEN** it is not pointed out

#### Scenario: Work from a requirement

- **WHEN** an intent repeats what an open work item of a requirement does
- **THEN** it is compared with what people wrote in the requirement and its slice, not with what the factory added

### Requirement: Detection never stops an intent

The system SHALL accept an intent whether or not similar work exists or was asked about.

#### Scenario: Continue anyway

- **WHEN** a person continues although a match was shown
- **THEN** the intent is accepted like any other

#### Scenario: Check not available

- **WHEN** the portal cannot ask for similar work
- **THEN** it submits the intent

#### Scenario: Client that does not ask

- **WHEN** a client submits an intent without asking for similar work
- **THEN** it is accepted as before

### Requirement: Matches respect access to projects

The system SHALL show as matches only work of projects that the caller has access to.

#### Scenario: Repository of another project

- **WHEN** a person asks about a repository of a project that they are not a member of
- **THEN** the answer is the same as for a repository that is not configured

#### Scenario: Repository that moved

- **WHEN** an open work item of the repository belongs to a project that the caller has no access to
- **THEN** it is not shown
