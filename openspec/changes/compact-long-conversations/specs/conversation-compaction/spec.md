# Spec Delta

## Purpose

Allows tasks that need more steps than fit into one context window.

## ADDED Requirements

### Requirement: Long conversations continue

The system SHALL shorten a conversation before it exceeds the context window, without ending the run.

#### Scenario: Threshold reached

- **WHEN** a conversation reaches the configured size
- **THEN** older turns are replaced by a summary and the run continues in the same sandbox

### Requirement: The task survives

The system SHALL keep the original task and rules word for word when it shortens a conversation.

#### Scenario: After shortening

- **WHEN** a conversation has been shortened
- **THEN** the next request contains the complete task and rules
