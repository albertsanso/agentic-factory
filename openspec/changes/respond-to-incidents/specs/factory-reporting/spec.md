# Spec Delta

## ADDED Requirements

### Requirement: Escaped defects are reported

The system SHALL report the escaped defects of delivered work for the same periods and projects as the other key figures, and SHALL list exactly the work items that it counts. A work item escaped when a person named it as the cause of a rollback or of a bug in production.

#### Scenario: Behind the figure

- **WHEN** a person opens the figure for escaped defects
- **THEN** exactly the counted work items are listed, with who named each and why

#### Scenario: Named twice

- **WHEN** a work item is named for two incidents
- **THEN** it counts once, in the period in which it was first named

#### Scenario: Named by mistake

- **WHEN** the person who may name it withdraws the link
- **THEN** it no longer counts

#### Scenario: An agent suspects a change

- **WHEN** only a report of an agent names a work item
- **THEN** it does not count
