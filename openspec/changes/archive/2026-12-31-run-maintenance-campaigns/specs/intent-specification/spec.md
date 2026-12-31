# Spec Delta

## MODIFIED Requirements

### Requirement: Work starts from an approved specification

The system SHALL start no stage that writes code before the requester has approved a specification of the intent, if the workflow of the work item has a specification stage. The brief of a campaign, approved by its start, SHALL count as this specification, unless the project needs one of its own.

#### Scenario: Clear intent

- **WHEN** an intent is clear
- **THEN** a specification is written, and the Coder starts only after the requester approved it

#### Scenario: Workflow without the stage

- **WHEN** a work item follows a workflow without a specification stage, such as `simple@1.2.0` or `tests@1.0.0`
- **THEN** it runs as before and nobody is asked for a specification

#### Scenario: Work of a campaign

- **WHEN** a work item belongs to a campaign, and neither the risk class of its project requires a specification nor its workflow a signature for it
- **THEN** its first stage is the one after the specification stage, and its specification is shown as the brief of the campaign with who approved it and when
