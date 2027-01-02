# asf-operations-persistence

Plain JDBC in the schema `operations`.

## Contents

- `DeploymentCheckRepositoryJdbc`, which writes `DeploymentRegressed` to the outbox with the decision; `IncidentRepositoryJdbc`, with optimistic versions and one open incident for each repository and fingerprint, its events and the lock of a repository.

## Rules

- A check is decided only while it is `PENDING`.
