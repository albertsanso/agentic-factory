# Spec Delta

## ADDED Requirements

### Requirement: Signatures are confirmed with the password

The system SHALL confirm a signature only to a person with a session who enters their password for it. The confirmation SHALL count once, within two minutes, for this person and for the one decision and content that it names. Wrong passwords SHALL count towards the same limit as those of the sign-in. The password SHALL NOT appear in a log, an error message or the journal.

#### Scenario: Wrong password

- **WHEN** a person enters a wrong password to sign
- **THEN** nothing is signed, and their session goes on

#### Scenario: Guessing with an open session

- **WHEN** somebody enters wrong passwords repeatedly at a session that was left open
- **THEN** they have to wait as at the sign-in

#### Scenario: Used for something else

- **WHEN** a confirmation is used a second time, by another person, or for another decision or content
- **THEN** the decision is rejected

#### Scenario: Stolen token

- **WHEN** somebody with only the API token of a user asks for a confirmation
- **THEN** it is refused, also with the right password

#### Scenario: User without a password

- **WHEN** a user who has no password has to sign
- **THEN** they cannot, and are told that they need one
