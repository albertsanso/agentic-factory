# Spec Delta

## ADDED Requirements

### Requirement: Releases are recorded

The system SHALL record who prepared, changed, submitted, took back, approved, refused or cancelled a release or made a statement for it, when its tags were created, and each deployment with its environment and whether the platform or a person reported it. The entries SHALL hold the project, the version and the digest, and no text of notes, statements or comments. The provenance of a change SHALL name its release and its deployments.

#### Scenario: Release signed

- **WHEN** a QA lead signs a release
- **THEN** the journal holds the project, the version, the role, their name and the digest

#### Scenario: Statement made

- **WHEN** a person explains a change from outside the factory
- **THEN** the journal holds which change and their name, and not the explanation

#### Scenario: Provenance of a deployed change

- **WHEN** an auditor asks for the provenance of a work item whose release is in production
- **THEN** the chain goes on from the merge commit to the release, its approvals and the deployment

#### Scenario: Merged and not released

- **WHEN** an auditor asks for a merged work item of a project with releases that is in none yet
- **THEN** the answer says so, and does not call the release missing

### Requirement: Signatures are recorded

The system SHALL record for each approval whether it was signed. It SHALL NOT record passwords or confirmations, nor refused attempts to sign as decisions.

#### Scenario: Signed and unsigned

- **WHEN** an auditor reads the decisions of a work item
- **THEN** each approval says whether it was signed
