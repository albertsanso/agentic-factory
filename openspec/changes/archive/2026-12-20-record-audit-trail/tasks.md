# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it, and update that file in the same task.

## 1. The journal

- [x] 1.1 Add the entity `AuditEntry`, its repository port that only appends and reads, and `RecordAuditEntryCommand` with its handler to `asf-governance-core`; verify with unit tests that an entry needs a type, a time and an event ID
- [x] 1.2 Add the migration of `governance.audit_entry` with its indexes and triggers, and the persistence; verify with a database test that entries come back in order, and that `update`, `delete` and `truncate` fail and leave them as they were
- [x] 1.3 Add `OutboxRecorder` to `asf-platform-messaging` and call it in `Outbox.append`; verify with a test that a recorder that fails leaves neither state nor event, and that a transaction that is rolled back leaves no entry
- [x] 1.4 Add `AuditRecorder` to the control plane with the mapping of the existing events, and register the handler; verify with tests that each `DomainEvent` is mapped or excluded, that an unmapped one fails the test, and that no entry holds findings, comments, feedback text or reasons

## 2. Who acted

- [x] 2.1 Pass the caller from `WorkItemController` to the commands for answer, retry, cancel, pause and resume, and record `WorkItemActionTaken`; verify that each action leaves one entry with the caller, that a refused action and a repeated cancel leave none, that the closing of a pull request leaves none of a person, and that a journal that refuses the entry leaves the work item as it was
- [x] 2.2 Pass the caller to `SetBudgetCommand` and record `BudgetChanged`; verify that the entry holds both amounts and the operator, also for the first change of a work item
- [x] 2.3 Record `EventReplayed` in the transaction of the replay; verify that a replay leaves an entry with the operator, and that one that is refused leaves none
- [x] 2.4 Add `requester` to `IntentReceived`; verify that the entry holds it, and that an event without it, from before the upgrade, still starts its workflow
- [x] 2.5 Read `merged_by` in `GitHubSourceHost` and add `mergedBy` to `PullRequestMerged`; verify with `FakeGitHub` that the entry holds the login and its source, and that a merge without one is still recorded

## 3. Runs and transcripts

- [x] 3.1 Add the role and agent version to `RunStarted`; verify that a run with two attempts leaves two starts with its version
- [x] 3.2 Add `contentSha256` to `ModelUsageRecorded`; verify that it equals the hash of the stored content, that it is null for omitted or missing content, that a repeated report leaves one entry, and that the hash is still there after the retention deleted the content
- [x] 3.3 Record `TranscriptRead` before `TranscriptController` answers; verify over HTTP that a read leaves an entry with the reader, that a refused request and an unknown run leave none, and that no content is returned if the entry cannot be written

## 4. Provenance

- [x] 4.1 Add `RunHistory` to `asf-agent-execution-api` with its query and in-process adapter; verify with a test that covers two runs, two attempts, a denied tool call and deleted content, and that nothing it returns holds content
- [x] 4.2 Add `findByCommit` to `ChangeDeliveryApi` and the indexes in `change_delivery`; verify that the merge commit and each pushed commit find the work item, and that another commit finds none
- [x] 4.3 Add `FindProvenanceQuery` to `asf-governance-core`; verify with tests the complete chain, work in progress, a change that needed no approval, and each kind of missing link
- [x] 4.4 Add the endpoints for provenance by work item and by commit and for the entries of the journal, with their access rules, and document them in the README; verify over HTTP that operator and auditor get them, that a requester and each process are refused, that unknown IDs and commits answer 404, and that `after` and `limit` page through the entries

## 5. The whole path

- [x] 5.1 Verify in `PullRequestIT` that the provenance by merge commit leads from the intent through a rework round and an approval to the person who merged, and names no missing link
- [x] 5.2 Describe the audit trail in the README: what it holds, what it protects against and what not, who reads it, the limits of the lookup by commit, that nothing deletes entries, the upgrade and the way back; correct in `docs/requirements/project-structure-and-modules.md` that there is no audit context and that who acted is not stored, and update the module index in `AGENTS.md`; verify that the documented commands run as written

## 6. Final check

- [x] 6.1 Run `./mvnw clean verify -Precovery` and `openspec validate record-audit-trail --strict`, and verify that both pass
