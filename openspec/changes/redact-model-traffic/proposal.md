# Proposal

## Why

Everything an agent reads goes to the model provider unchanged. A credential or personal data in a repository, a command's output or an intent leaves the network.

## What Changes

- Detect and replace secrets in all content sent to models.
- Do the same for configured kinds of personal data.
- Record that something was redacted, without its value.

## Capabilities

### New Capabilities

- `model-redaction`: removing secrets and personal data from model requests

### Modified Capabilities

None.

## Impact

- **Affected:** `CompleteConversationCommandHandler`. Must keep conversations append-only, because Claude can reject a conversation whose earlier turns changed.
- **Roadmap phase:** 1
- **Depends on:** nothing

## Open Questions

- Which kinds of personal data count, and in which languages?
