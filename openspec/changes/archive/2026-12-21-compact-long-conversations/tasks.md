# Tasks

Group 1 decides whether the rest is built as designed: do not start group 2 before 1.3 is done.

## 1. Check the assumption about cost

- [x] 1.1 First widen `asf.exclude.smoke` in `asf-e2e-tests/pom.xml` from `**/SmokeIT.java` to `**/*SmokeIT.java`, as the billed test would otherwise run in every build, and name the new test in the rule about `SmokeIT` in the root `AGENTS.md`. Then add `CompactionSmokeIT` (decision 7), which calls Claude directly and prints the usage of each iteration. Verify that it compiles with `./mvnw test-compile -pl asf-e2e-tests -am`, and with a dummy API key and no other credentials that `./mvnw verify` does not select it
- [x] 1.2 **(owner)** Run it with `./mvnw clean verify -Psmoke -pl asf-e2e-tests -am -Dit.test=CompactionSmokeIT -Dfailsafe.failIfNoSpecifiedTests=false`. It calls the real, billed Claude API and is expected to cost less than 2 US dollars. Verify that it prints the usage of the summary and of the calls after it
- [x] 1.3 Record the measured usage in design.md. Verify that the three points of decision 7 hold; if one does not, stop and decide again with the owner

## 2. Gateway

- [x] 2.1 Add `mayCompact` to `CompletionRequest` and `ModelRequest`, and `COMPACTED` and `NOT_COMPACTED` to both `Outcome` types, with the mapping in `Contract`. Verify in `CompletionControllerTest` over HTTP that both outcomes arrive, and that a request without the field is read as not allowed
- [x] 2.2 Add the threshold to `ModelRoute` and set it in `CompleteConversationCommandHandler` only if the call allows it. Verify in `CompleteConversationCommandHandlerTest`: allowed, not allowed, turned off
- [x] 2.3 Send the beta header, the edit with trigger, pause and instructions, and read the block in `AnthropicModelProvider` (decisions 4 and 5). Verify in `AnthropicModelProviderTest`: no edit without a threshold and without a summary; trigger 1,000,000 with a summary and no threshold; a summary is sent back as it came; a block without content gives `NOT_COMPACTED` with the stop reasons `compaction` and `refusal`; the usage of the summary is reported
- [x] 2.4 Verify in `RedactorTest` that a placeholder that occurs only before the summary is restored in a tool call after it, that a new secret after the summary gets an unused number, and that the repeated prompt gets the same placeholders
- [x] 2.5 Write `replacesTurnsBefore` and the redacted summary in `TranscriptContent` (decision 6). Verify with unit tests: the entry of a summary, the position of the entry after it, the entry of a failed summary, and a secret in the summary
- [x] 2.6 Add `asf.llm.compact-at-tokens` to the gateway (decision 8). Verify with a test of the runtime that the default is 150,000, that 0 and 50,000 start, and that 49,999 and negative values stop the start with the name of the setting
- [x] 2.7 Document the setting, the summary in "Transcripts" and the upgrade order in README, and update the `AGENTS.md` of `asf-llm-gateway` and its `-api`, `-core`, `-adapter-anthropic` and `-runtime`. Verify that they name the setting, both outcomes and the rule that conversations are always sent in full

## 3. Worker

- [x] 3.1 Handle both outcomes in `Agent` (decisions 2 and 3). Verify in `AgentTest`: after `COMPACTED` the conversation holds all earlier turns, the summary and the same prompt; after `NOT_COMPACTED` it is unchanged and exactly the next ten calls send `mayCompact = false`; both count as model calls and neither as an unusable answer; two shortenings in one run
- [x] 3.2 Update the `AGENTS.md` of `asf-agent-worker` and `asf-agent-worker-core`, and the comment on `Turn`. Verify that they say what happens after a summary

## 4. End to end

- [x] 4.1 Let `FakeClaude` answer a request that carries the edit with a summary, once per conversation and only for intents marked for it, and refuse a request whose turns before the summary changed. Verify with a `DeliveryIT` case: the work item is done, the call after the summary holds the task, a secret read before the summary is written correctly after it, the cost includes the summary, and the transcript holds the summary, the replaced turns and positions without a gap
- [x] 4.2 Add a `DeliveryIT` case in which `FakeClaude` gives no summary. Verify that the work item is done and that the following calls do not ask again
- [x] 4.3 Update "First slice" in `docs/requirements/project-structure-and-modules.md`. Verify that it names the threshold and its default
- [x] 4.4 Run `./mvnw clean verify` and verify that everything passes

## Workflow follow-up

- Archive the change after review, which syncs `conversation-compaction` and `run-transcripts` into `openspec/specs/`.
- Run `python3 openspec/roadmap.py` after archiving.
