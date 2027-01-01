# Spec Delta

## ADDED Requirements

### Requirement: Pull requests lead to their issue

The system SHALL name, in the description of the pull request of work from an issue, that issue in the form with which GitHub closes it on the merge. It SHALL show the text that came from the issue so that it mentions nobody and closes no other issue.

#### Scenario: Merge

- **WHEN** people merge such a pull request into the default branch
- **THEN** GitHub closes its issue

#### Scenario: Issue that names others

- **WHEN** the description of the issue holds a closing keyword with the number of another issue, or a mention
- **THEN** the pull request closes only its own issue, and its description notifies nobody of the mention

#### Scenario: Work without an issue

- **WHEN** the pull request of work from the API is opened
- **THEN** its description is as before
