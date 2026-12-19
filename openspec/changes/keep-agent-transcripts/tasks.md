# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it, and update that file in the same task. Test secrets must be invented values, assembled in the test, so that no scanner reports this repository.

## 1. The control plane stores content

- [ ] 1.1 Add the optional content to `ModelCallUsage`, with a missing one read as none, and to the command and `ModelCall`, but not to `ModelUsageRecorded`; verify with a test that a report without content is recorded as before and that the event holds no content
- [ ] 1.2 Add the migration and the persistence of `model_call_content`, written with the model call in one transaction; verify over HTTP in `FirstSliceTest` that a repeated report leaves one entry, that content with a null character is stored and read back unchanged, and that a late report of the first attempt is stored under that attempt
- [ ] 1.3 Add the query for the transcript of a run, with attempts kept apart and entries in the order of the design; verify with a test that covers two attempts, turns sent again after a cut-off answer, and an omitted entry

## 2. Operators and auditors read transcripts

- [ ] 2.1 Add the role `auditor` to `ApiUsers` and `scripts/identities.sh`, refuse `approves` for it, and document it in the README; verify in the tests of the users file that the role is read and that an auditor with `approves` stops the start with a message that names the entry, and by running the script with the new role
- [ ] 2.2 Add `GET /runs/{runId}/transcript` and the access rules for auditors, and document the endpoint in the README; verify over HTTP that operator and auditor get the transcript, that a requester and each process are refused, that an auditor can use every `GET` of a requester, and that every other public operation refuses them

## 3. Transcripts expire

- [ ] 3.1 Record the end of work items from `WorkItemDone` and `WorkItemCancelled`, and verify with a test that a repeated event keeps the first time and that the workflow of a cancelled work item still starts
- [ ] 3.2 Delete expired content on a schedule and leave it out when reading, with `ASF_TRANSCRIPT_RETENTION` in the configuration table of the README; verify with a fixed clock that content goes after the retention, that usage and cost stay, that content of a blocked work item stays, that late content is deleted by the next pass, and that a retention of zero stops the start

## 4. The gateway reports content

- [ ] 4.1 Add the attempt to `CompletionRequest` and send it from `Agent`; verify in their tests that it is sent, and that a request without one is answered and reported without content
- [ ] 4.2 Ask for summarized thinking in `AnthropicModelProvider` and return the summary in `ModelAnswer`; verify with `FakeClaude` or the adapter's tests that the request carries the setting, that the summary is returned, that thinking before a fallback is left out, and that the thinking blocks are sent back unchanged
- [ ] 4.3 Redact the copy of an answer in `Redactor`; verify in `RedactorTest` that known values become their placeholder, that new ones become `[redacted:<kind>:answer]`, also in nested arguments, and that the original answer is untouched
- [ ] 4.4 Build the content in `CompleteConversationCommandHandler` and queue it through `UsageRecorder`; verify in their tests the first and a later call, a cut-off answer, one that breaks off, content above the limit, a failing redaction of the answer that does not fail the call, and that no log line holds content

## 5. The whole path

- [ ] 5.1 Verify in `DeliveryIT`, with a repository whose file holds an invented key: the transcripts of Coder and Tester hold the prompts, the summary of the reasoning, the tool calls with their results and the final answer; none holds the key; and each tool call that the ledger recorded is found by its ID
- [ ] 5.2 Verify in `RecoveryIT` that the calls that were answered before a worker is killed are in the transcript of the first attempt, and those of the second attempt in its own
- [ ] 5.3 Describe transcripts in the README: what they hold and what can be missing, who reads them, how long they live, backups, and the order of the upgrade and the way back; correct what `docs/requirements/project-structure-and-modules.md` says about transcripts; and verify with `grep` that no document still says that conversations are not kept, apart from the original overview

## 6. Final check

- [ ] 6.1 Run `./mvnw clean verify -Precovery` and `openspec validate keep-agent-transcripts --strict`, and verify that both pass
- [ ] 6.2 **(owner)** Run the smoke test with the real Claude API, which costs money, and verify that the transcript holds summaries of the reasoning and that Claude accepts the conversation to its end; add the result to `docs/verification.md`
