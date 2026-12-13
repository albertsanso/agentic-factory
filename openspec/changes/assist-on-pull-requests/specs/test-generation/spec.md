# Spec Delta

## Purpose

Improves the safety net of a module without changing its behaviour.

## ADDED Requirements

### Requirement: Coverage work changes tests only

The system SHALL limit a coverage request to test code and report the gain in coverage.

#### Scenario: Defect found

- **WHEN** a new test shows a defect in the product code
- **THEN** the defect is reported and the product code is unchanged
