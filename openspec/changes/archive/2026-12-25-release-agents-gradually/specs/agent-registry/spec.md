# Spec Delta

## MODIFIED Requirements

### Requirement: New work uses the released version

The system SHALL give a work item the released version of a role when it first runs that role, unless a canary of the role names the repository of the work item: it SHALL then give it the version of the canary. Each role has one released version. A role that has none when the system starts SHALL get the highest version among the definition folders as its released version; versions are compared by number, not as text.

#### Scenario: Several versions

- **WHEN** the folders define the versions 1.9.0 and 1.10.0 of a role that has no released version
- **THEN** 1.10.0 becomes the released version, and a work item that runs that role for the first time gets it

#### Scenario: Higher version published

- **WHEN** a higher version than the released one is added and the system restarts
- **THEN** work items that run that role for the first time still get the released version

#### Scenario: Return to an earlier version

- **WHEN** a person releases an earlier version again
- **THEN** work items that run that role for the first time get that version

#### Scenario: Folder of the released version removed

- **WHEN** the folder of the released version is removed and the system restarts
- **THEN** new work still gets that version until a person releases another one, as long as the role has another folder

#### Scenario: Role without a version

- **WHEN** a workflow definition names a role that has no version among the folders
- **THEN** the system does not start, and names the workflow and the role

#### Scenario: Repository of a canary

- **WHEN** a canary of a role names a repository and a work item of that repository first runs the role
- **THEN** it gets the version of the canary
