# Proposal

## Why

A question such as "why was this line written" (UC-12) has no answer that one can ask for. Most of the facts are stored by now: the agent version and prompt of each run, its model and tool calls, its transcript, reports, changes and gate decisions. But nothing joins them, and nothing leads from a commit to them. Some facts are not stored at all: who answered, retried, cancelled, paused or resumed work, changed a budget, replayed an event, merged the pull request or read a transcript. The hash that could prove what a transcript said is deleted together with the transcript.

## What Changes

- Return the provenance of a change, by work item or by commit: intent and requester, runs with agent versions and models, model and tool calls, reports, risk, approvals, people's actions and the merge. Links that should be there and are not are named.
- Keep an append-only journal in governance of what people did, with their name, and of the milestones of work items, runs, gates and pull requests.
- Keep the SHA-256 of the content of each model call in the journal, so that it outlives the transcript.
- Record who merged the pull request, and each time somebody reads a transcript.
- Write a journal entry in the transaction of what it records. If the entry cannot be written, the action does not happen.
- Only operators and auditors may read provenance and the journal.

Not in this change:

- Protection against somebody who controls the control plane or administers the database. The journal refuses changes by mistakes and stray statements. A separate owner of the tables, or a chain of hashes that is anchored elsewhere, would be a change of its own.
- Conversations. The journal holds hashes and names, and the content stays in transcripts (`keep-agent-transcripts`), under their access and retention rules.
- The line itself: `git blame` leads from a line to a commit, and provenance from the commit on.
- Screens (`trace-agent-runs`) and audit packs of releases (`sign-off-releases`).
- Deleting journal entries. Nothing deletes them for now.

## Capabilities

### New Capabilities

- `audit-trail`: append-only journal of actions and milestones, and provenance of changes

### Modified Capabilities

None.

## Impact

- **Affected:** `Outbox` in `asf-platform-messaging` (a hook in the transaction of each event) and the replay of events; `asf-governance` (journal, provenance, two endpoints); `asf-work-management`, `asf-agent-execution` and `asf-change-delivery` (the acting person in commands and events, the hash in `ModelUsageRecorded`, who merged, and read contracts for provenance); `SecurityConfiguration` and the wiring in the control plane.
- **Upgrade:** only the control plane. Work from before has no entries, and its provenance says so.
- **Roadmap phase:** 1
- **Depends on:** `add-agent-registry`, `add-risk-gates`, `govern-tool-calls`, `meter-model-usage`, `keep-agent-transcripts`
- **Depended on by:** `trace-agent-runs`, `sign-off-releases`, `merge-low-risk-changes`
