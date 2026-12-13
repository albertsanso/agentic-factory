# Spec Delta

## Purpose

Keeps long model calls reliable when network components sit between the processes.

## ADDED Requirements

### Requirement: Long calls stay alive

The system SHALL send data at least every 15 seconds while a model call is in progress.

#### Scenario: Long answer behind a proxy

- **WHEN** an answer takes 10 minutes behind a proxy with an idle timeout of 60 seconds
- **THEN** the worker receives the complete answer

### Requirement: Abandoned calls stop

The system SHALL end the call to the provider when its worker disconnects.

#### Scenario: Worker dies

- **WHEN** a worker is killed during a model call
- **THEN** the call to the provider is cancelled
