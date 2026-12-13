# Spec Delta

## Purpose

Supports reviewers with findings, a risk summary and suggested tests.

## ADDED Requirements

### Requirement: Pull requests are reviewed on request

The system SHALL comment on a pull request with findings, a risk summary and suggested tests, and SHALL NOT approve or merge it.

#### Scenario: New commits

- **WHEN** commits are added after a review
- **THEN** only new or still open findings are reported
