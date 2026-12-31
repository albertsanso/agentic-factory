# Spec Delta

## ADDED Requirements

### Requirement: Campaigns are recorded

The system SHALL record who started, stopped, resumed and ended a campaign and who left out a repository, and that the factory stopped one, with the cause. The entries SHALL hold no text of the brief or of a reason. The provenance of a work item of a campaign SHALL name the campaign, the digest of its brief, and who approved it and when.

#### Scenario: Stopped by its failures

- **WHEN** a campaign stops because of its failure rate
- **THEN** the journal holds the campaign, the cause and the figures, and names no person

#### Scenario: Change of a campaign

- **WHEN** an auditor asks for the provenance of a merged change of a campaign
- **THEN** it leads to the campaign and the person who approved its brief, and no specification is called missing
