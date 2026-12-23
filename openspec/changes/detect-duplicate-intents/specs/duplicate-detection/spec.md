# Spec Delta

## Purpose

Keeps the factory from doing the same work twice when several people ask for the same result.

## ADDED Requirements

### Requirement: Duplicates are detected

The system SHALL point out open work items that ask for the same result.

#### Scenario: Same request twice

- **WHEN** an intent repeats an open work item
- **THEN** the requester can join it or continue with a new one
