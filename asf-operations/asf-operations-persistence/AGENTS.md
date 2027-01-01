# asf-operations-persistence

Plain JDBC in the schema `operations`.

## Contents

- `DeploymentCheckRepositoryJdbc`, which writes `DeploymentRegressed` to the outbox with the decision.

## Rules

- A check is decided only while it is `PENDING`.
