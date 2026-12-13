# Spec Delta

## Purpose

Makes every change explainable afterwards to reviewers and compliance officers.

## ADDED Requirements

### Requirement: Changes are traceable to their intent

The system SHALL return, for a change, its intent, work item, runs, agent and model versions, tool calls and approvals.

#### Scenario: Audit request

- **WHEN** an auditor asks for the provenance of a change
- **THEN** the complete chain is returned, and missing links are named

### Requirement: The audit trail cannot be rewritten

The system SHALL NOT allow audit records to be changed or deleted before their retention ends.

#### Scenario: Attempt to change

- **WHEN** any process tries to change a stored record
- **THEN** the attempt fails
