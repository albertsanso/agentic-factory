# asf-operations-persistence

Plain JDBC in the schema `operations`.

## Contents

- `DeploymentCheckRepositoryJdbc`, which writes `DeploymentRegressed` to the outbox with the decision; `IncidentRepositoryJdbc`, with optimistic versions and one open incident for each repository and fingerprint, its events and the lock of a repository.

- `RunbookRepositoryJdbc`, which writes `RunbookApproved` to the outbox with the approval.

## Rules

- A handler of an event runs in the transaction of its delivery. What must survive that process, as the start of an action before the platform is asked, is stored with `durably`.

- A check is decided only while it is `PENDING`.
