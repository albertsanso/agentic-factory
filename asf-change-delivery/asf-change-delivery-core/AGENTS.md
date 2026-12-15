# asf-change-delivery-core

The domain of delivery. Plain Java, no framework.

## Contents

- `domain.model`: `ChangeSet` (one per work item) and `ChangeSetStatus`
- `domain.event`: `PullRequestOpenedEvent`, `DeliveryFailedEvent`
- `domain.port`: `ChangeSetRepository` (with `exclusively`, a lock per work item), `DeliveryTargets`, `SourceHost` (the host of the repository), `Workspace` (the push), `Credential`
- `application.deliverchange`: `DeliverChangeCommand` and its handler, the whole delivery
- `application.withdrawchangeset`, `findpullrequest`, `finddelivers`
- `PullRequestDescription`: title, commit message and body; `DeliveryRefused`: a failure that repeating cannot fix

## Rules

- `DeliveryRefused` is permanent and becomes `DeliveryFailed`; any other exception is transient and the outbox repeats the event.
- Deliver only the change that was approved: refuse one whose digest differs from the stored one or from the approved one of the last gate.
- Everything agents wrote goes into the description in code spans, so that mentions, issue numbers and closing keywords do nothing. The body is cut at 65,536 characters.
- The commit is deterministic (author `asf[bot]`, date `createdAt`), so a repeated push changes nothing.
- A cancel marks the set withdrawn first and then cleans up on the host; a delivery that finds it withdrawn cleans up after itself.
- Never put a token in a message, a log or a command line.

## Dependencies

- Uses: `asf-change-delivery-api`, `asf-work-management-api`, `asf-agent-execution-api`, `asf-governance-api`, `commons-core`
- Used by: `asf-change-delivery-persistence`, `-adapter-api`, `-rest-api`, `-adapter-github`, `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-change-delivery/asf-change-delivery-core -am` (`DeliverChangeTest`, `PullRequestDescriptionTest`).
