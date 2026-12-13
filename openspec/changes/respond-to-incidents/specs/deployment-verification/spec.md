# Spec Delta

## Purpose

Detects changes that cause harm in production soon after they arrive there.

## ADDED Requirements

### Requirement: Deployments are verified

The system SHALL compare the telemetry after a deployment with the time before, and report a regression with its probable cause.

#### Scenario: Error rate rises

- **WHEN** the error rate rises after a deployment
- **THEN** the owner is notified and a rollback is proposed
