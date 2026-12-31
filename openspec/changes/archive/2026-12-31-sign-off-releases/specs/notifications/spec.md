# Spec Delta

## ADDED Requirements

### Requirement: Approvers are told about releases

The system SHALL send a direct message to each person who can decide a release when it is submitted, and SHALL follow it up like an open gate. The message SHALL name the project and the version with a link, SHALL hold no text of the release, and SHALL offer no decision.

#### Scenario: Release submitted

- **WHEN** a release needs the release manager and the QA lead
- **THEN** each of them gets one message, and a person who made a statement for the release gets none

#### Scenario: Taken back

- **WHEN** a release is taken back or refused before everybody decided
- **THEN** the messages say that it no longer waits

### Requirement: Signed approvals are not given in chat

For a gate that needs signatures, the message SHALL have a link to the portal in place of the button to approve. An approval from chat SHALL be rejected. Changes can still be requested in chat.

#### Scenario: Gate with signatures

- **WHEN** a code owner gets the message about such a gate
- **THEN** it says that approving needs a signature in the portal, and offers to request changes

#### Scenario: Approval sent anyway

- **WHEN** an approval of such a gate arrives from chat
- **THEN** it is rejected with the reason, and the gate stays open
