# Proposal

## Why

Everything an agent reads goes to the model provider unchanged. A credential or personal data in a repository, a command's output or an intent leaves the network.

## What Changes

- Detect secrets in the prompts and tool results sent to models, and replace each with a placeholder.
- Do the same for kinds of personal data that the operator switches on: email addresses, IBANs and payment card numbers. All are off by default.
- Put the real values back into the arguments of the model's tool calls, so that an agent can edit a file that holds a secret without destroying it. Reports keep the placeholders.
- Send nothing if redaction fails.
- Record the kind and place of each redaction with the usage of the model call, without its value.

## Capabilities

### New Capabilities

- `model-redaction`: removing secrets and personal data from model requests, and restoring them in tool calls

### Modified Capabilities

- `model-usage-metering`: the report of a model call also names what was redacted from it

## Impact

- **Affected:** `CompleteConversationCommandHandler` and `UsageRecorder` in the LLM gateway; `ModelCallUsage`, `ModelUsageRecorded` and the storage of model calls in `asf-agent-execution`; the rules that `Agent` adds to each prompt. Must keep conversations append-only, because Claude can reject a conversation whose earlier turns changed.
- **Out of scope:** names, postal addresses and other personal data without a checkable format; secrets in changes, reports and the database.
- **Roadmap phase:** 1
- **Depends on:** nothing
