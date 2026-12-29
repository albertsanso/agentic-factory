# Spec Delta

## ADDED Requirements

### Requirement: Definitions can ask for signatures

The system SHALL let a definition say for each gate, for the scopes of iterations and for releases that approvals must be signed. A definition that does not say so SHALL need no signature.

#### Scenario: Definition from before

- **WHEN** a definition that was published before signatures existed is read again
- **THEN** it is the same version with the same content, and its gates need no signature

#### Scenario: Signature without approvers

- **WHEN** a definition asks for signatures of scopes and names no approver of them
- **THEN** the system does not start, and names the file and the setting

### Requirement: Definitions can govern releases

The system SHALL let a definition that results in a change and has a specification stage say which approver roles sign off a release, whether they sign, and whether an audit pack is made. Projects that follow a definition without these rules SHALL have no releases.

#### Scenario: No specification

- **WHEN** a definition has rules for releases and no stage that writes a specification
- **THEN** the system does not start, and names the file, as nothing would say what the tests must cover

#### Scenario: Requester as approver

- **WHEN** a definition names `requester`, or nobody, as approver of releases
- **THEN** the system does not start, and names the file and the setting

#### Scenario: Definition of a review

- **WHEN** a definition that results in a review or a diagnosis has rules for releases
- **THEN** the system does not start, and names the file and the setting

### Requirement: Workflows with releases are shipped

The system SHALL ship `standard@1.2.0`, with the stages, gates and iterations of `standard@1.1.0` and releases that a `release-manager` approves without a signature. It SHALL ship `regulated@1.0.0`, which plans work and runs tasks in parallel, requires iterations, asks a code owner at every tier, and needs signatures for the specification, the scope of an iteration, each change, and each release by a `release-manager` and a `qa-lead`, with an audit pack.

#### Scenario: Harmless change

- **WHEN** a change of tier 0 in a project with `regulated@1.0.0` passed its last stage
- **THEN** it waits for the signature of a code owner

#### Scenario: Project with Standard

- **WHEN** a project follows `standard@1.1.0` and the system is upgraded
- **THEN** the project keeps its version and has no releases until an operator chooses 1.2.0

#### Scenario: Default project

- **WHEN** new work of the default project follows `standard@1.2.0`
- **THEN** it goes through the same stages and gates as before, and nobody is asked for a release
