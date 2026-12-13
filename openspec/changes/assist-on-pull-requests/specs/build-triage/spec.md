# Spec Delta

## Purpose

Shortens the time between a failed build and its repair.

## ADDED Requirements

### Requirement: Failed builds are diagnosed

The system SHALL report the probable cause of a failed build and whether the build is flaky.

#### Scenario: Flaky test

- **WHEN** a test fails and passes again without a change
- **THEN** it is reported as flaky and no code change is proposed
