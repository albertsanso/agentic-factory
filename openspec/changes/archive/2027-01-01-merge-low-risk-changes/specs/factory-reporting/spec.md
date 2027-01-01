# Spec Delta

## ADDED Requirements

### Requirement: Automatic merges are accepted by their review

The system SHALL count a pull request that the factory merged as accepted without changes only after a person reviewed it and found no defect, and as not accepted after a review that found one. Without a review it SHALL leave it out of the share, and SHALL report the number left out for this by itself. What counts against acceptance for other pull requests SHALL count here too.

#### Scenario: Not reviewed

- **WHEN** the factory merged a pull request that was not drawn, or whose review is still open
- **THEN** it counts for lead time and cost, and is left out of the share of acceptance

#### Scenario: No defect found

- **WHEN** the review of a pull request that the factory merged found no defect, and nobody had asked for changes before
- **THEN** it counts as accepted without changes

#### Scenario: Defect found

- **WHEN** the review of a pull request that the factory merged found a defect
- **THEN** it counts as not accepted, with that reason

#### Scenario: Returned at a gate

- **WHEN** a person asked for changes at a gate about the change, and the factory merged it later
- **THEN** it counts as not accepted, whatever its review found

### Requirement: Reviews of merges are among the pending decisions

The system SHALL give the signed-in user the merged changes that wait for a review that they can give, each with the time since when it waits. While automatic merging is stopped, it SHALL show operators that on the overview, with who stopped it and since when.

#### Scenario: Own work

- **WHEN** a code owner requested the work whose merge was drawn
- **THEN** it is not in their list, and is in that of another code owner of the project

#### Scenario: Stopped

- **WHEN** automatic merging is stopped
- **THEN** operators and auditors see it on the overview
