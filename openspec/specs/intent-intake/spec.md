# intent-intake Specification

## Purpose

Defines which intents the factory accepts, so that requesters learn about mistakes at submission and not after agents have started.

## Requirements

### Requirement: Intents name a configured repository

The system SHALL accept an intent only if its repository is configured, and SHALL tell the requester which field is wrong otherwise.

#### Scenario: Unknown repository

- **WHEN** an intent names a repository that is not configured
- **THEN** it is rejected with a client error that names the repository, and no work item is created

#### Scenario: Known repository

- **WHEN** an intent names a configured repository
- **THEN** it is accepted and a work item is created

### Requirement: Configured repositories can be listed

The system SHALL list the names of the configured repositories without revealing their URLs.

#### Scenario: List repositories

- **WHEN** a requester asks for the repositories
- **THEN** the names are returned, and no URL or credential is revealed
