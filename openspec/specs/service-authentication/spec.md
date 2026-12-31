# service-authentication Specification

## Purpose

Ensures that only known callers reach each process, so that the factory can run outside a single machine.

## Requirements

### Requirement: Internal calls are authenticated

Each process SHALL reject calls from callers that it cannot identify.

#### Scenario: Unknown caller

- **WHEN** a request without a valid identity reaches any internal endpoint
- **THEN** it is refused as unauthenticated and has no effect

#### Scenario: Key that is not registered

- **WHEN** a caller proves its identity with a key that the receiver does not know for that process
- **THEN** the request is refused as unauthenticated

### Requirement: Proofs of identity are short-lived and bound to one receiver

The system SHALL limit the proof of identity that a process sends to the receiver it is meant for and to a few minutes.

#### Scenario: Proof passed on

- **WHEN** a process uses the proof that it received from a caller to call another process
- **THEN** the call is refused

#### Scenario: Expired proof

- **WHEN** a proof is used after it expired, beyond a small tolerance for differing clocks
- **THEN** the call is refused

#### Scenario: Work that outlasts a proof

- **WHEN** an agent works for longer than a proof is valid
- **THEN** its run continues without interruption

### Requirement: Identities have least privilege

The system SHALL allow each process only the operations its role needs, and SHALL refuse every operation that is not explicitly allowed to the caller.

#### Scenario: Worker asks for a sandbox

- **WHEN** an agent worker calls the execution process directly
- **THEN** the call is refused

#### Scenario: Tool gateway claims a run

- **WHEN** the tool gateway tries to claim a run
- **THEN** the call is refused

#### Scenario: API user calls an internal operation

- **WHEN** an API user, also an operator, tries to claim a run or to report usage
- **THEN** the call is refused

#### Scenario: Process uses the public API

- **WHEN** an agent worker tries to submit an intent or to raise a budget
- **THEN** the call is refused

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

### Requirement: API users have the rights of their role

The system SHALL let requesters submit intents to the projects that they have access to, and read, answer, retry, pause, resume and cancel the work of those projects. It SHALL let only operators also change budgets, set up and change projects, and list or replay failed events, and SHALL give them access to every project. It SHALL let auditors read the work of every project, and SHALL refuse them everything that changes it.

#### Scenario: Requester raises a budget

- **WHEN** a requester tries to change the budget of a work item
- **THEN** the request is refused, and the budget stays as it was

#### Scenario: Operator raises a budget

- **WHEN** an operator changes the budget of a work item
- **THEN** the new budget applies

#### Scenario: Requester works with the work of others

- **WHEN** a requester answers a blocked work item that another user submitted to a project of both
- **THEN** the answer is accepted

#### Scenario: Auditor reads work

- **WHEN** an auditor reads a work item, its changes or its cost
- **THEN** they get it

#### Scenario: Auditor acts on work

- **WHEN** an auditor submits an intent, cancels a work item or changes a budget
- **THEN** the request is refused and has no effect

#### Scenario: Requester sets up a project

- **WHEN** a requester tries to set up or change a project
- **THEN** the request is refused and has no effect

### Requirement: Requesters are authenticated

The system SHALL take the requester of an intent from the authenticated identity, not from the request body.

#### Scenario: Forged requester

- **WHEN** an authenticated user submits an intent in another person's name
- **THEN** the intent is recorded under the user's own identity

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

### Requirement: API users can have approver roles

The system SHALL let the user configuration give requesters and operators approver roles, in addition to their role. In a project, a role SHALL count only for the members to whom the project assigns it; in the default project it counts for everybody who has it. It SHALL NOT let an auditor have any. Neither of the roles requester and operator SHALL include the right to decide a gate.

#### Scenario: Operator without an approver role

- **WHEN** an operator without an approver role approves a gate
- **THEN** the decision is refused

#### Scenario: Requester with an approver role

- **WHEN** a requester who has the approver role `code-owner` approves the work of somebody else in the default project
- **THEN** the approval counts

#### Scenario: Role withdrawn

- **WHEN** an approver role was removed from a user and the control plane was restarted
- **THEN** their further decisions for that role are refused, and earlier ones still count

#### Scenario: Process decides a gate

- **WHEN** an agent worker or a gateway tries to decide a gate
- **THEN** the call is refused

#### Scenario: Malformed approver role

- **WHEN** the user configuration has an empty or malformed approver role
- **THEN** the control plane stops with a message that names the entry

#### Scenario: Auditor with an approver role

- **WHEN** the user configuration gives an auditor an approver role
- **THEN** the control plane stops with a message that names the entry

#### Scenario: Role without an assignment

- **WHEN** a user has the approver role `code-owner`, and the project of a gate assigns that role to others only
- **THEN** their decision is refused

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

### Requirement: Passwords cannot be guessed quickly

The system SHALL refuse further attempts to sign in under a name for a short time after several wrong passwords in a row, whether a user has that name or not, and SHALL NOT end existing sessions or refuse API tokens because of it.

#### Scenario: Right password during the pause

- **WHEN** somebody enters the right password right after several wrong ones
- **THEN** it is not checked, and they are told to try again later

#### Scenario: Other users

- **WHEN** attempts under one name are being refused
- **THEN** another user can still sign in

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
