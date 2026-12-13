# asf-agent-execution-core

Run lifecycle: leases, attempts, tokens and collecting changes.

## Contents

- `RunService`: implements `RunApi`, `RunQueue`, `RunAccess`
- `RunRepository`: outbound port; it also records the events
- `RunToken`: creates and hashes run tokens

## Rules

- Only the hash of a token is stored.
- On success the changes are read from the sandbox, never taken from the agent. A `REJECTED` collection fails the run; other sandbox errors leave the run open so it can be reported or claimed again.
- Claiming a later attempt destroys the sandbox of the previous one.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-execution-api`
- Used by: `asf-agent-execution-persistence`

## Tests

`./mvnw test -pl asf-agent-execution/asf-agent-execution-core -am` (`RunServiceTest`).
