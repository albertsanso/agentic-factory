# Spec Delta

## MODIFIED Requirements

### Requirement: Pull requests describe the work

The system SHALL give each pull request a title from the intent and a description with the intent, the risk tier and its reasons, the decisions at gates with their approvers, the latest report of each stage marked as written by an agent, the open and the accepted findings of the checks, the coverage that the factory measured if a stage required a gain, and the work item.

#### Scenario: Report with mentions

- **WHEN** an agent's report names a user with `@`, an issue with `#`, or contains a keyword that closes an issue
- **THEN** the description shows the text, and the platform notifies nobody and closes nothing because of it

#### Scenario: Open findings

- **WHEN** a change with a new dependency is delivered
- **THEN** the description lists the finding with its severity, location, source and licence

#### Scenario: Gain in coverage

- **WHEN** a change whose workflow requires a gain in coverage is delivered
- **THEN** the description shows the coverage before and after, apart from what agents wrote
