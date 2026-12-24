# Spec Delta

## MODIFIED Requirements

### Requirement: API users are authenticated

The system SHALL accept calls to the public API only with the token of a configured user, or with a valid session that a configured user started.

#### Scenario: No token

- **WHEN** somebody submits an intent or reads a work item without a token or with an unknown one
- **THEN** the request is refused as unauthenticated and has no effect

#### Scenario: Removed user

- **WHEN** a user was removed from the configuration and the control plane was restarted
- **THEN** their token is refused, and so are the sessions that they started

#### Scenario: Same rights

- **WHEN** a user calls the API with a session
- **THEN** they may do exactly what they may do with their token, and are recorded under the same name

### Requirement: Processes do not run without authentication

Each process SHALL refuse to start if a key or user configuration that it needs is missing or invalid, and SHALL name the problem.

#### Scenario: Missing key

- **WHEN** a process that calls others starts without its key
- **THEN** it stops with a message that names the missing file

#### Scenario: Password in readable form

- **WHEN** the user configuration has a password that is no hash
- **THEN** the control plane stops with a message that names the entry and does not repeat the password

#### Scenario: Invalid user

- **WHEN** the user configuration has an unknown role, or the same name or token twice
- **THEN** the control plane stops with a message that names the entry

### Requirement: Credentials stay secret

The system SHALL NOT store API tokens or passwords in readable form, SHALL store passwords only as salted hashes that are slow to compute, and SHALL NOT write tokens, passwords or private keys to logs or error responses.

#### Scenario: Refused call is logged

- **WHEN** a call is refused
- **THEN** the log names the operation and the caller, if known, but not the token

#### Scenario: Agent looks for credentials

- **WHEN** an agent searches its sandbox for credentials of the factory
- **THEN** it finds no key and no API token

### Requirement: Sessions are limited

The system SHALL end a session when its user signs out, when its time is over, and when the password or the API token of the user was replaced. A session SHALL survive a restart of the control plane.

#### Scenario: Sign out

- **WHEN** a user signs out and somebody then sends the same session
- **THEN** the call is refused as unauthenticated

#### Scenario: Time is over

- **WHEN** a session is used after its time is over
- **THEN** the call is refused as unauthenticated

#### Scenario: Password replaced

- **WHEN** the password of a user was replaced and the control plane was restarted
- **THEN** sessions started with the old password are refused

#### Scenario: Token replaced

- **WHEN** the token of a user was replaced in the configuration and the control plane was restarted
- **THEN** the sessions of that user are refused

#### Scenario: Restart

- **WHEN** the control plane restarts with the same users
- **THEN** signed-in users go on without signing in again

### Requirement: Sessions cannot be stolen or misused by a page

The system SHALL keep the session out of reach of scripts, SHALL NOT keep the password in the page or its storage, and SHALL refuse a call that changes something with a session unless the portal itself sent it.

#### Scenario: Another site

- **WHEN** a page of another site makes the browser of a signed-in approver send an approval
- **THEN** the call is refused and the gate stays open

#### Scenario: Script in the portal

- **WHEN** a script reads everything that the browser keeps for the portal
- **THEN** it finds neither the password nor the session

#### Scenario: Stolen database

- **WHEN** somebody reads the stored sessions
- **THEN** they cannot use them to call the API

### Requirement: Only people start sessions

The system SHALL start a session only for the name and password of a configured user, SHALL NOT say why it refused another attempt, and SHALL take as long to refuse an unknown name as a wrong password.

#### Scenario: Wrong password or unknown name

- **WHEN** somebody signs in with a wrong password, or with a name that no user has
- **THEN** no session starts, the answer is the same for both, and neither it nor the log holds the password

#### Scenario: User without a password

- **WHEN** somebody signs in with the name of a user who has only an API token
- **THEN** it is refused like a wrong password

#### Scenario: Unknown token

- **WHEN** somebody signs in with an API token in place of a password, known or unknown
- **THEN** no session starts, and neither the answer nor the log holds the token

#### Scenario: Process signs in

- **WHEN** a session is requested with the proof of identity of a process
- **THEN** it is refused

## ADDED Requirements

### Requirement: Passwords cannot be guessed quickly

The system SHALL refuse further attempts to sign in under a name for a short time after several wrong passwords in a row, whether a user has that name or not, and SHALL NOT end existing sessions or refuse API tokens because of it.

#### Scenario: Right password during the pause

- **WHEN** somebody enters the right password right after several wrong ones
- **THEN** it is not checked, and they are told to try again later

#### Scenario: Other users

- **WHEN** attempts under one name are being refused
- **THEN** another user can still sign in
