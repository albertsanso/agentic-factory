# Spec Delta

## MODIFIED Requirements

### Requirement: Credentials are short-lived

The system SHALL use credentials that are limited to one repository, to pushing and pull requests, and to reading checks, commit statuses and the logs of checks, and that expire within an hour. To run failed jobs again and to read deployments it SHALL use separate credentials that can each do nothing else, only for a repository whose settings ask for it. It SHALL keep them out of sandboxes, prompts, logs, error messages, URLs and files.

#### Scenario: Push

- **WHEN** a branch is pushed
- **THEN** the credential is used outside the sandbox only, and appears neither in the arguments of a process nor in a file of the workspace

#### Scenario: Other repository

- **WHEN** a credential issued for one repository is used for another
- **THEN** the platform refuses it

#### Scenario: Error from the platform

- **WHEN** Git or the platform fails with a message that contains the credential
- **THEN** neither the log nor the reason of the work item contains it

#### Scenario: Missing App settings

- **WHEN** a repository is configured for pull requests and the credentials of the App are missing or unreadable
- **THEN** the control plane does not start, and names what is missing

#### Scenario: Missing read permission

- **WHEN** the App may not read the checks or logs of a repository
- **THEN** the pull request is still followed for reviews, conflicts, merges and closings, and the control plane logs once which permission is missing

#### Scenario: Jobs are run again

- **WHEN** the system runs the failed jobs of a build again
- **THEN** it uses a credential for that repository that can neither push nor comment, and no other call uses it

#### Scenario: Repetition not allowed

- **WHEN** no repository allows repetitions
- **THEN** the system never asks for a credential that can run jobs

#### Scenario: Deployments not permitted

- **WHEN** the installation has not accepted the permission to read deployments
- **THEN** pull requests and their checks are followed as before, the log names the permission once, and deployments can still be reported
