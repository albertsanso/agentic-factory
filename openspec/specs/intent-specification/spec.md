# intent-specification Specification

## Purpose
Makes sure that the factory builds what the requester meant, by agreeing on a specification with testable criteria before code is written.

## Requirements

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

### Requirement: Unclear intents lead to questions

The system SHALL block the work item with the questions of the Analyst when an intent allows different interpretations that lead to different results. It SHALL store no specification then.

#### Scenario: Unclear intent

- **WHEN** the intent allows different interpretations
- **THEN** the work item is blocked with all open questions, and no code is written until the answer arrives

#### Scenario: Answer arrives

- **WHEN** a person answers the questions
- **THEN** the Analyst runs again with the questions and the answer

#### Scenario: Small gap

- **WHEN** the Analyst fills a small gap itself instead of asking
- **THEN** the specification lists that as an assumption, so that the requester sees it before approving

### Requirement: Specifications have testable criteria

The system SHALL accept a specification only if it has a summary and at least one acceptance criterion, and each criterion has a text and an ID that is unique in the specification. A specification SHALL also be able to name assumptions, what is out of scope, and design notes.

#### Scenario: No criterion

- **WHEN** the Analyst answers with a specification without criteria, or with the same ID twice
- **THEN** it is not accepted, and the run ends without a specification

### Requirement: Specifications are versioned

The system SHALL keep every version of a specification unchanged, and SHALL show which version the requester approved, with the time. Only the specification stage SHALL create versions.

#### Scenario: Changes requested

- **WHEN** the requester asks for changes to a specification
- **THEN** the Analyst gets that version with the comment, a new version is stored that needs its own approval, and the earlier one stays readable

#### Scenario: Answer in a later stage

- **WHEN** a person answers a question of the Coder after the approval
- **THEN** later runs receive the answer, and the approved specification stays as it is

#### Scenario: Returned to the specification

- **WHEN** a gate of a later stage returns the work to the specification stage
- **THEN** a new version is written, and no code is written until the requester approved it

### Requirement: Later agents follow the specification

The system SHALL give every run after the specification stage the approved specification with the intent, marked as approved by the requester, and SHALL NOT give it versions that were not approved.

#### Scenario: Second version approved

- **WHEN** the requester rejected the first version and approved the second
- **THEN** the Coder and every agent after it receive the second version only

#### Scenario: Rework after the pull request opened

- **WHEN** a failed check returns the work to the Coder
- **THEN** the Coder receives the approved specification and the feedback, and the requester is not asked again

### Requirement: Coverage of the criteria is reported

The system SHALL report for each acceptance criterion of the approved specification which tests cover it according to the Tester, or that none does. An uncovered criterion SHALL appear as needing attention at the gate about the change, and SHALL NOT hold the work.

#### Scenario: Criterion without a test

- **WHEN** the Tester names no passing test for a criterion
- **THEN** the report names it as not covered, with the reason that the Tester gave

#### Scenario: Criterion left out

- **WHEN** the Tester does not mention a criterion, or the version of the Tester cannot report on criteria
- **THEN** the criterion is shown as not reported, and not as covered

#### Scenario: Unknown criterion

- **WHEN** the Tester reports on an ID that the approved specification does not have
- **THEN** that entry does not count for any criterion

### Requirement: Specifications are visible

The system SHALL show all versions of the specification of a work item to whoever may read the work item. The pull request SHALL describe the approved version and the coverage of its criteria, marked as written by agents, and the provenance SHALL name each version with the run that wrote it.

#### Scenario: Read a specification

- **WHEN** a person asks for the specifications of a work item
- **THEN** they get every version with its criteria, and see which one was approved

#### Scenario: No specification

- **WHEN** a person asks for the specifications of a work item whose workflow has no specification stage
- **THEN** the answer is an empty list

#### Scenario: Pull request

- **WHEN** a change with an approved specification is delivered
- **THEN** its description holds the criteria, each with the tests that cover it or a note that none does

### Requirement: Specifications keep the criteria of a requirement

The system SHALL accept a specification of a work item that belongs to a requirement only if it has a criterion with the ID of each acceptance criterion that the work item serves. It SHALL be able to have further ones.

#### Scenario: Criterion left out

- **WHEN** the Analyst leaves out one of these IDs
- **THEN** the run ends without a specification, the work item is blocked, and the reason names the ID

#### Scenario: Further criterion

- **WHEN** the Analyst adds a criterion with an ID of its own
- **THEN** the specification is accepted, and the coverage of that criterion does not count for the requirement

#### Scenario: Intent without a requirement

- **WHEN** the work item belongs to no requirement
- **THEN** its specification is judged as before
