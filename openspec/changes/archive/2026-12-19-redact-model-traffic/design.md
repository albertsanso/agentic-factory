# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- The LLM gateway keeps no conversation. The worker holds it and sends all of it with every call, in the original text.
- A conversation only grows. Claude can reject one whose earlier turns changed, and a changed turn also loses the prompt cache.
- `ModelAnswer.turn` is the answer in the provider's own format, which the worker sends back unread. `toolCalls` is a separate, parsed copy that the worker executes.
- `edit_file` needs an exact match of `old_text`, and `write_file` replaces the whole file. An agent that only knows a placeholder would fail with the first and destroy the value with the second.
- `core` modules use no frameworks.

```
 worker (original text)         LLM gateway                     Claude
   prompts, tool results  --> redact, build mapping -->  placeholders only
   toolCalls: real values <-- restore from mapping  <--  tool call
   turn, text: placeholders <------ unchanged -------<-  answer
```

## Goals / Non-Goals

**Goals:**

- The redacted form of a conversation is a pure function of the conversation, the run ID and the configuration.
- A false positive costs the model some information, but never damages a file.

**Non-Goals:**

- Finding every secret. Detection is best effort; see the risks.
- Looking for secrets that the model writes itself. The provider has them already. `keep-agent-transcripts` stores answers, so it has to decide about them.
- An endpoint or a page that shows redactions. `record-audit-trail` reads them from the event.

## Decisions

### Redact and restore in the handler of the gateway core

A domain service, `Redactor`, in `asf-llm-gateway-core` takes a `ModelRequest` and returns the redacted request, the mapping from placeholders to values, and the new redactions. `CompleteConversationCommandHandler` calls it after the budget check and before the provider, and restores `toolCalls` of the answer.

This is the one place that every model call passes, whatever the vendor.

*Alternatives:* the tool gateway would miss intents and reports of earlier stages. The Anthropic adapter would have to be repeated for each vendor. A wrapper around `ModelProvider` could not hand the redactions to `UsageRecorder`.

### Rebuild the mapping for each call

The mapping is derived from the request and dropped after the answer. Nothing has to be stored or protected, and a restart or a second gateway changes nothing.

*Alternative:* a mapping kept per run is faster, but it is a store of secrets, and a restart would lose it in the middle of a run.

### Scan in order, never backwards

The units of text are the system prompt, then each user message and each tool result in the order of the conversation. For each unit, the redactor detects values, adds new ones to the known values, and replaces all known values, the longest first. A later unit never affects an earlier one, so the redacted form of a conversation is a prefix of the redacted form of every longer one.

Assistant turns are skipped. Tool descriptions and output schemas are too: they are configuration of the factory.

*Alternative:* replacing a value everywhere once it is known would remove it from turns sent before. But the provider has those already, and the changed turn can make it reject the conversation.

### Placeholders: kind, run and number

A placeholder is `[redacted:<kind>:<run tag>-<n>]`, such as `[redacted:github-token:3f9a1c07-1]`. The run tag is the first 8 hexadecimal digits of the SHA-256 of the run ID, and `n` counts the values of the conversation in order of detection.

- The kind tells the model what it is looking at, and the form is easy to find in a review.
- The run tag is needed because the Coder's report is part of the Tester's prompt. With a number alone, the Tester's first value would take the place of the Coder's.
- The detector ignores text in this form, so a quoted placeholder is not redacted again.

*Alternative:* a hash of the value is stable without counting, but short values, such as card numbers, can be found by trying all of them.

### Restore only in the arguments of tool calls

Placeholders are replaced in every string of the parsed arguments, at any depth, but not in names of fields. `turn` stays as the provider gave it, and `text` keeps its placeholders, so a secret does not reach reports, the next stage or a pull request through them.

Placeholders that are not in the mapping stay as they are. A guess could insert the wrong secret.

This gives an agent nothing that it lacked: it already reads and copies these files in its sandbox with commands.

*Alternatives:* refusing calls with placeholders in the tool gateway is simpler, but leaves agents stuck at files with many matches. An instruction in the prompt alone enforces nothing.

The rules that `Agent` adds to each prompt say that such a placeholder stands for a withheld value and can be used unchanged in tool calls.

### Detect formats, not randomness

Rules are written in code, each with a kind:

| Kind | What it matches |
| --- | --- |
| `private-key` | a PEM block of a private key, also without its end |
| `aws-access-key`, `github-token`, `gitlab-token`, `slack-token`, `google-api-key`, `anthropic-api-key`, `openai-api-key`, `asf-token` | the documented prefix and length |
| `jwt` | three base64url parts, of which the first decodes to a JSON header |
| `url-password` | the password in `scheme://user:password@host` |
| `credential` | a literal of at least 8 characters assigned to a name such as `password`, `secret`, `token` or `api_key` |
| `email`, `iban`, `payment-card` | personal data, if switched on; IBANs and card numbers only with valid check digits |

Only the value is replaced, not the name it is assigned to. `credential` ignores variable references, function calls and placeholders.

The patterns use bounded or possessive repetition, because the text is untrusted and up to 60 KB per tool result.

*Alternatives:* a measure of randomness also finds unknown formats, but flags Git hashes and lockfiles, which agents need. The rules of gitleaks are broader, but are written for the regular expressions of Go and would have to be translated and kept up to date.

### Personal data is off by default and limited to checkable formats

`ASF_LLM_REDACT_PERSONAL_DATA` takes a comma-separated list of `email`, `iban` and `payment-card`, and is empty by default. These formats do not depend on a language. Email addresses occur in much source code and in Git history, so each operator decides.

Secrets are always redacted; there is no switch.

*Alternative:* recognising names needs a language model of its own, and makes many mistakes in source code.

### Redactions travel with the usage

`ModelCallUsage` and `ModelUsageRecorded` get a list of redactions, each with a kind and a place: the ID of the tool call, or `prompt`. Tool call IDs are those that `ToolCallLedger` records, so the tool is known too. The delivery, retries and access rules of usage reports apply unchanged.

The gateway reports the turns after the last assistant turn. These can repeat: after a truncated answer, the worker sends the same tool results again. So `asf-agent-execution` stores a redaction under run, place and kind, and ignores one that exists. Consumers of the event do the same.

*Alternative:* a separate report and event would cover calls that the provider rejected, at the price of a second queue and endpoint. The next answered call of the run reports those turns, unless the run ends first.

### Fail closed

Any exception of the redactor becomes a `ModelFailure` that cannot be retried, with a fixed message and the class of the exception, but neither its message nor its cause, because these can quote the text.

## Risks / Trade-offs

- [Detection misses unknown formats, values that an agent encodes, a private key read from its second line, or a secret cut by the output limit] → Best effort, documented in the README. Repositories should hold no production secrets.
- [A false positive hides text that the agent needs, such as a token in a test] → Tool calls restore the value, and the kind in the placeholder explains it. The rules have tests for values that must not match.
- [The agent changes a placeholder or copies one from a report, and writes it into a file] → The rules in the prompt, and a form that stands out in the diff.
- [A restored value contains characters that the shell interprets] → The sandbox is the boundary, as for every command.
- [New rules or kinds change the earlier turns of a run that is under way, and Claude rejects them] → Deploy them when no run is active; otherwise such a run can fail and must be retried.
- [Each call scans the whole conversation again] → The time is linear and small next to a model call. A test sets a limit for a large conversation.

## Migration Plan

1. Upgrade the control plane first. It adds the table for redactions and treats a missing list, in reports and in events that are still pending, as empty.
2. Upgrade the gateway and the worker while no run is active, because the first redaction of a conversation can change its earlier turns.

To roll back, return the gateway to its earlier version. The table can stay.
