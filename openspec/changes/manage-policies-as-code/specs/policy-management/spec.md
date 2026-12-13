# Spec Delta

## Purpose

Lets the people responsible for policy change it safely, without a platform release.

## ADDED Requirements

### Requirement: Policies are versioned

The system SHALL record the version of the policy behind every decision.

#### Scenario: Policy changed later

- **WHEN** a policy changes after a decision
- **THEN** the decision can still be explained with the version that applied

### Requirement: Policies are tested before use

The system SHALL evaluate a new policy version against sample decisions and report the differences before it applies.

#### Scenario: Policy opens a hole

- **WHEN** a new version would allow what a mandatory rule forbids
- **THEN** it is rejected

### Requirement: Missing decisions deny

The system SHALL deny an action when no policy decision can be obtained.

#### Scenario: Engine unavailable

- **WHEN** the policy engine does not answer
- **THEN** the action is denied and the agent is told that the failure is temporary
