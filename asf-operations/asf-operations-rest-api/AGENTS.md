# asf-operations-rest-api

HTTP side.

## Contents

- `DeploymentCheckController`, `IncidentController` (`GET /incidents`, `GET /incidents/{id}`), and `AlertController` (`POST /alerts`, the body of an Alertmanager webhook, for users with the role `monitor` alone).

## Rules

- The rule of each endpoint is in `SecurityConfiguration`.
