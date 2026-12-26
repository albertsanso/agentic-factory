# asf-orchestrator-rest-api

HTTP for operators about workflows of the orchestrator.

## Contents

- `FailedTransitionController`: `GET /transitions/failed` lists the transitions whose workflow ended in an error, `POST /transitions/{id}/retry` runs one again (404 if unknown, 409 if it has not failed or was retried)

## Rules

- No logic; `FailedTransitions` of `asf-orchestrator-dbos` decides.

## Dependencies

- Uses: `asf-orchestrator-dbos`
- Used by: `asf-control-plane-runtime`
