# Proposal

## Why

Only tool calls need a token. Anyone who can reach the ports can submit intents, claim runs and receive their tokens, spend the model budget, or start sandboxes. That is why every process listens only on `127.0.0.1`, which rules out running them on more than one machine.

## What Changes

- Give every process an identity of its own, a key pair, and check the identity of the caller on every internal call.
- **BREAKING:** People and systems need an API token for the public API. The requester of an intent is the owner of the token; `requester` in the request body is ignored.
- Limit each identity to the operations it needs. API users are requesters or operators; only operators change budgets and see or replay failed events.
- Refuse to start without the needed keys. There is no switch that turns authentication off.
- Add a script that creates the keys and API tokens.

Out of scope:

- Sign-in with an identity provider. It comes with `add-web-portal`, which is the first to need it.
- Rights per work item or repository: every API user sees all work.
- Storing who answered, cancelled or changed a budget (`record-audit-trail`).
- Encryption by default. TLS can be configured, see design.md.

## Capabilities

### New Capabilities

- `service-authentication`: identity and authorisation between processes and for API users

### Modified Capabilities

None.

## Impact

- **Affected:** New modules `asf-platform-security` and `asf-platform-web`; all five runtimes; `asf-work-management-rest-api`; the tests that call the APIs; README. The `*-client` modules and the other `*-rest-api` modules stay as they are.
- **Dependencies:** Spring Security, managed by Spring Boot, and Nimbus JOSE + JWT in the version that it is built with.
- **Setup:** Existing installations need keys and tokens before the upgrade.
- **Roadmap phase:** 1
- **Depends on:** nothing
