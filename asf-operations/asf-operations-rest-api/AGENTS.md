# asf-operations-rest-api

HTTP side.

## Contents

- `DeploymentCheckController`, `IncidentController` (`GET /incidents`, `GET /incidents/{id}`), and `AlertController` (`POST /alerts`, the body of an Alertmanager webhook, for users with the role `monitor` alone).

- `RunbookController` (`GET /runbooks`, `POST /runbooks/{name}/{version}/approvals`).

## Rules

- The rule of each endpoint is in `SecurityConfiguration`.
- `POST /incidents/{id}/close` and `/hotfix`, for the approver role `on-call`.
