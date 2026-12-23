# Spec Delta

## ADDED Requirements

### Requirement: Specifications are decided in the portal

The portal SHALL show at a gate about a specification the intent, the specification with its criteria and assumptions, and what changed since the version before, in place of a change and its findings. It SHALL allow a decision only about the version that it shows.

#### Scenario: First version

- **WHEN** the requester opens the gate about the specification of their intent
- **THEN** they see their own words next to the summary, the criteria and the assumptions, and can approve or ask for changes

#### Scenario: Next version

- **WHEN** the requester opens the gate about a second version
- **THEN** they see their earlier comment and which criteria were added, changed or removed

#### Scenario: Specification cannot be shown

- **WHEN** the specification cannot be loaded, or is not the version that the gate is about
- **THEN** the portal says so and offers no decision

### Requirement: Work items show their specification

The portal SHALL show the latest specification of a work item, whether it was approved, and for each criterion the tests that cover it, marked as the words of agents.

#### Scenario: Not tested yet

- **WHEN** the Tester has not finished yet
- **THEN** the criteria are shown as not tested yet, and not as uncovered or passed

#### Scenario: Workflow without a specification

- **WHEN** the workflow of a work item has no specification stage
- **THEN** the page shows no section for a specification
