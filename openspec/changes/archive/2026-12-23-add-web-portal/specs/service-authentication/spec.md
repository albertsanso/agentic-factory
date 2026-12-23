# Spec Delta

## MODIFIED Requirements

### Requirement: API users are authenticated

The system SHALL accept calls to the public API only with the token of a configured user, or with a valid session that was started with such a token.

#### Scenario: No token

- **WHEN** somebody submits an intent or reads a work item without a token or with an unknown one
- **THEN** the request is refused as unauthenticated and has no effect

#### Scenario: Removed user

- **WHEN** a user was removed from the configuration and the control plane was restarted
- **THEN** their token is refused, and so are the sessions that they started

#### Scenario: Same rights

- **WHEN** a user calls the API with a session
- **THEN** they may do exactly what they may do with their token, and are recorded under the same name

## ADDED Requirements

### Requirement: Sessions are limited

The system SHALL end a session when its user signs out, when its time is over, and when the token that started it is no longer valid. A session SHALL survive a restart of the control plane.

#### Scenario: Sign out

- **WHEN** a user signs out and somebody then sends the same session
- **THEN** the call is refused as unauthenticated

#### Scenario: Time is over

- **WHEN** a session is used after its time is over
- **THEN** the call is refused as unauthenticated

#### Scenario: Token replaced

- **WHEN** the token of a user was replaced in the configuration and the control plane was restarted
- **THEN** sessions started with the old token are refused

#### Scenario: Restart

- **WHEN** the control plane restarts with the same users
- **THEN** signed-in users go on without signing in again

### Requirement: Sessions cannot be stolen or misused by a page

The system SHALL keep the session out of reach of scripts, SHALL NOT let the browser store the API token, and SHALL refuse a call that changes something with a session unless the portal itself sent it.

#### Scenario: Another site

- **WHEN** a page of another site makes the browser of a signed-in approver send an approval
- **THEN** the call is refused and the gate stays open

#### Scenario: Script in the portal

- **WHEN** a script reads everything that the browser keeps for the portal
- **THEN** it finds neither the API token nor the session

#### Scenario: Stolen database

- **WHEN** somebody reads the stored sessions
- **THEN** they cannot use them to call the API

### Requirement: Only people start sessions

The system SHALL start a session only for the token of a configured user, and SHALL NOT say why it refused another one.

#### Scenario: Unknown token

- **WHEN** somebody signs in with an unknown token
- **THEN** no session starts, and neither the answer nor the log holds the token

#### Scenario: Process signs in

- **WHEN** a session is requested with the proof of identity of a process
- **THEN** it is refused
