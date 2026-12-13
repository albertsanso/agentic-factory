# sandbox-lifecycle Specification

## Purpose

Guarantees what callers are told about sandboxes and their changes over the life of a sandbox.

## Requirements

### Requirement: A sandbox that has ended is reported as gone

The system SHALL answer a request for the changes of a sandbox that no longer exists with no changes, including when the sandbox ends while they are being collected.

#### Scenario: Ended before the request

- **WHEN** the changes of an ended sandbox are requested
- **THEN** the answer is that there are no changes to collect, and no error is reported

#### Scenario: Ends during collection

- **WHEN** the sandbox ends while its changes are being collected
- **THEN** the answer is the same as for a sandbox that had already ended

#### Scenario: Collection fails in a living sandbox

- **WHEN** collecting fails and the sandbox still exists
- **THEN** the error is reported
