# Proposal

## Why

Only tool calls need a token. Anyone who can reach the ports can submit intents, claim runs and receive their tokens, spend the model budget, or start sandboxes. That is why every process listens only on `127.0.0.1`, which rules out running them on more than one machine.

## What Changes

- Give every process an identity and check it on every internal call.
- Authenticate people and systems that use the public API, and take the requester from that identity.
- Limit each identity to the operations it needs.

## Capabilities

### New Capabilities

- `service-authentication`: identity and authorisation between processes and for API users

### Modified Capabilities

None.

## Impact

- **Affected:** All `*-rest-api`, `*-client` and runtime modules; new `asf-platform-security` and `asf-platform-web`. **BREAKING** for API callers.
- **Roadmap phase:** 1
- **Depends on:** nothing

## Open Questions

- Mutual TLS, or signed tokens from an identity provider?
- Which identity provider do people sign in with?
