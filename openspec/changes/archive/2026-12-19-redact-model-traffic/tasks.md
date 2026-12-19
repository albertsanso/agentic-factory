# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Test secrets must be invented values, assembled in the test, so that no scanner reports this repository.

## 1. Redact a conversation

- [x] 1.1 Add the rules for secrets to `asf-llm-gateway-core`, and verify with a new test that has, for each kind of the design, values that match and values that must not: Git hashes, UUIDs, lockfile checksums, variable references and placeholders
- [x] 1.2 Add the rules for email addresses, IBANs and payment card numbers, and verify that each works only when switched on and that wrong check digits do not match
- [x] 1.3 Verify with hostile input of 60 KB for each rule, such as long runs of one character and openings without an end, that no rule takes more than a second
- [x] 1.4 Add `Redactor` with placeholders, the mapping and the new redactions, update the `AGENTS.md`, and verify with a new `RedactorTest`: a value seen twice has one placeholder, a value recognised late leaves earlier turns alone, assistant turns are not touched, two runs have different placeholders, and for a conversation of many turns the redacted form of every prefix is a prefix of the whole
- [x] 1.5 Add restoring to it, and verify: values in nested lists and objects are restored, unknown placeholders and those of another run stay, and redacting a restored text gives the same placeholder again

## 2. The gateway uses it

- [x] 2.1 Redact in `CompleteConversationCommandHandler` before the provider and restore `toolCalls` after it, and verify in `CompleteConversationCommandHandlerTest`: the provider sees only placeholders, tool calls carry the real value, `turn` and `text` are unchanged, and a failing redactor means no call to the provider and a failure without content that cannot be retried
- [x] 2.2 Read `ASF_LLM_REDACT_PERSONAL_DATA` in `LlmGatewayApplication`, update the `AGENTS.md` of the runtime and the configuration table in the README, and verify with a test of the wiring that it is empty by default and that an unknown kind stops the start with a message that names it
- [x] 2.3 Explain placeholders in the rules of `Agent`, update the `AGENTS.md` of `asf-agent-worker-core` if it describes them, and verify in its tests that the system prompt contains the explanation

## 3. Redactions are recorded

- [x] 3.1 Add the redactions to `ModelCallUsage`, `ModelUsageRecorded`, `ModelCall` and its event, with a missing list read as empty; add the migration with the key run, place and kind; update the `AGENTS.md` of the changed modules; and verify in `RecordModelCallCommandHandlerTest` and over HTTP in `FirstSliceTest` that a redaction is stored and in the event, that a repeated one leaves one row, and that a report and a pending event without the list still work
- [x] 3.2 Report the redactions of the new turns through `UsageRecorder`, and verify in `UsageRecorderTest` and `CompleteConversationCommandHandlerTest`: a redaction in an older turn is not reported again, a truncated answer reports the same place and kind, and no log line contains the value

## 4. Agents work with redacted files

- [x] 4.1 Verify in `DeliveryIT` with a repository whose file holds an invented key: no request that `FakeClaude` received contains the key, an `edit_file` call that quotes the placeholder succeeds, the delivered patch keeps the key, the report holds the placeholder, and the redaction is stored with the tool call
- [x] 4.2 Describe in the README what is redacted, what can get through, and the order of the upgrade; correct "Redaction and caching are missing" in `docs/requirements/project-structure-and-modules.md` and the planned items in `asf-llm-gateway/AGENTS.md`; and verify with `grep` that no document still calls redaction missing, apart from the original overview

## 5. Final check

- [ ] 5.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass
- [ ] 5.2 **(owner)** Run the smoke test with the real Claude API, which costs money, on a repository with an invented key, and verify that Claude uses the placeholder unchanged and accepts the conversation to its end; add the result to `docs/verification.md`
