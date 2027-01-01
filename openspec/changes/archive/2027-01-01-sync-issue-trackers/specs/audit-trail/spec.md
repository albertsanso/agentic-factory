# Spec Delta

## ADDED Requirements

### Requirement: Work from issues is traceable

The provenance of a work item from an issue SHALL name the issue, the account that set the label and when. An answer given in an issue SHALL be in the journal under the name of the person in the factory.

#### Scenario: Change from an issue

- **WHEN** an auditor asks for the provenance of a merged change that began with an issue
- **THEN** it leads to the issue and the person who set the label

#### Scenario: Answer in an issue

- **WHEN** a requester answers a question in the issue
- **THEN** the journal holds the answer as an action with their name, and not its text

#### Scenario: Label without effect

- **WHEN** a person without permission sets the label
- **THEN** the journal holds nothing about it
