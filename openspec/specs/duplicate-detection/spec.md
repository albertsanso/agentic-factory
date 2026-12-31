# duplicate-detection Specification

## Purpose

Keeps the factory from doing the same work twice when several people ask for the same result.

## Requirements

### Requirement: Duplicates are detected

The system SHALL point out, on request and before an intent is submitted, open changes of its repository whose words say that they ask for the same result. It SHALL compare neither work that is done or cancelled, nor reviews, diagnoses and requests for tests, and checking SHALL create nothing.

#### Scenario: Same request twice

- **WHEN** a person submits in the portal an intent that repeats an open work item
- **THEN** that work item is shown before anything is created, and the person can open it or continue with a new one

#### Scenario: Very short request

- **WHEN** an intent of one or two words repeats the text of an open work item
- **THEN** that work item is pointed out

#### Scenario: One common word

- **WHEN** an intent shares only a common word with an open work item
- **THEN** the work item is not pointed out

#### Scenario: Reviews, diagnoses and requests for tests

- **WHEN** an intent has the words of an open review, diagnosis or request for tests
- **THEN** it is not pointed out

#### Scenario: Joining

- **WHEN** the person opens the existing work item instead
- **THEN** no work item is created, and its requester stays the only one

#### Scenario: Ended work

- **WHEN** an intent repeats a work item that is done or cancelled
- **THEN** it is not pointed out

#### Scenario: Work from a requirement

- **WHEN** an intent repeats what an open work item of a requirement does
- **THEN** that work item is pointed out, and text that the factory added to it does not count

#### Scenario: Requirement split into several pieces

- **WHEN** an intent repeats one of several open pieces of a split requirement
- **THEN** that piece is pointed out, and the others are not because of the description that they share

### Requirement: Detection never stops an intent

The system SHALL accept an intent whether or not similar work exists or was asked about.

#### Scenario: Continue anyway

- **WHEN** a person continues although a match was shown
- **THEN** the intent is accepted like any other

#### Scenario: Check not available

- **WHEN** the portal cannot ask for similar work, or gets no answer within 3 seconds
- **THEN** it submits the intent

#### Scenario: Text changed after the check

- **WHEN** a person changes the text or the repository while matches are shown, and submits
- **THEN** the portal asks again for the new text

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
- **THEN** it is not shown, and does not take the place of a match that they may see

#### Scenario: Who may ask

- **WHEN** an operator asks for similar work, or an auditor does
- **THEN** the operator gets an answer like a requester, and the auditor is refused, as for submitting an intent
