# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- Only the execution process knows the configured repositories (`asf.sandbox.repositories`). The control plane reaches it through `SandboxApi`, which `ContextConfiguration` already provides.
- `WorkItemController` reaches the domain only through the command and query bus.

## Goals / Non-Goals

**Goals:**

- A request that names an unknown repository creates nothing and costs no model call.

**Non-Goals:**

- Checking that a configured repository can be cloned, or that its image exists. That still shows when the first sandbox is created.
- Checking again after intake. A repository removed from the configuration later is still rejected at sandbox creation.

## Decisions

### The execution process is asked at each submission

`SandboxApi.repositories()` answers the configured names, served as `GET /repositories` by the execution process. `SubmitIntentCommandHandler` calls it, as `asf-work-management-core` may use another context's `api`.

Alternatives:

- **Let the control plane read `config/repositories.yaml`.** Two processes would then have to hold the same file, and they can differ.
- **Cache the names in the control plane.** It would accept or reject on stale data, to save one local call per intent.

### Intake is refused while the execution process is unreachable

The owner chose this. No work could run without that process, and accepting unchecked would bring back the late failure. The answer is 503, so that the requester can tell it from a mistake of their own (400).

### A rejection is a value, not an exception

The handler answers a failed `DomainCommandResponse` with an `IntentRejection` (`UnknownRepository` or `RepositoriesUnavailable`). The controller turns it into a problem detail that names the field. The listing query fails the same way, and answers 503.

### Names are listed by the control plane

`GET /repositories` on the control plane pushes `FindRepositoriesQuery`. Requesters only talk to the control plane. `SandboxApi.repositories()` returns names only, so no URL can leak.

## Risks / Trade-offs

- [Submitting now needs the execution process] → Documented in the README. It has to run for any work anyway.
- [An execution process that accepts the connection but hangs holds a submission for up to the client's read timeout of 5 minutes] → Accepted: the listing does no work there, so no such case is known.
