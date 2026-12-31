# Spec Delta

## ADDED Requirements

### Requirement: People sign in the portal

The portal SHALL ask for the password when an approval must be signed, SHALL say before it is sent what is signed and that name and time are recorded, and SHALL mark signed approvals wherever it shows decisions. It SHALL NOT keep the password.

#### Scenario: Signing a change

- **WHEN** a code owner approves a change at a gate that needs signatures
- **THEN** the button says that they sign, the password is asked for, and the gate shows the signature with name, role and time

#### Scenario: Wrong password

- **WHEN** the password is wrong
- **THEN** the portal says so, nothing is decided, and a comment that was written stays

#### Scenario: Content changed meanwhile

- **WHEN** what is signed changes while the person enters their password
- **THEN** the signature is refused, and the portal shows the new content

### Requirement: Releases are managed in the portal

The portal SHALL list the releases of a project and show each with its commits, work items, changes from outside, criteria with their tests or statements, builds, notes, decisions, tags and deployments. It SHALL let those who may do so prepare, edit, submit and cancel a release, and SHALL show first what still holds the sign-off.

#### Scenario: Something is open

- **WHEN** a criterion has no test and one change from outside is not explained
- **THEN** both are named at the top with what can be done, and the release cannot be submitted

#### Scenario: Draft of the notes

- **WHEN** the agent has finished a draft and a person has edited the notes meanwhile
- **THEN** the draft is shown next to the text, marked as written by an agent, and replaces it only when the person takes it

#### Scenario: Auditor

- **WHEN** an auditor opens a release with an audit pack
- **THEN** they can download the pack and can change nothing

### Requirement: Decisions about releases are with the others

The portal SHALL list the releases that the user can decide with the other open decisions, and SHALL include them in the number that it shows on every page. It SHALL show statements of people and changes from outside before the decision, and SHALL allow a decision only about the content that it shows.

#### Scenario: Sign-off

- **WHEN** a QA lead opens a release that waits for them
- **THEN** they see the traceability matrix, the statements, the changes from outside and the notes before the button to sign

### Requirement: Work items show their release

The page of a work item SHALL show the release that holds it and where it was deployed, and SHALL say when a merged work item of a project with releases is in none yet.

#### Scenario: In production

- **WHEN** the release of a work item reached production
- **THEN** its page shows the version, the environment and the time

#### Scenario: Project without releases

- **WHEN** the project has no releases
- **THEN** the page says nothing about them
