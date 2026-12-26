# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. A new endpoint needs a rule in `SecurityConfiguration` and a row in `FirstSliceTest`; a new answer that the portal reads needs its example and a row in `PortalExamplesTest`. Each group leaves `scripts/verify.sh all` green and can be merged alone.

## 1. The trace over the API

- [x] 1.1 Add the migration with `run_attempt`, `model_call.attempt` and their backfill, and write both from then on. Verify against PostgreSQL a lost lease, success, failure, cancellation while queued and while running, a repeated report, a model call whose content was omitted, and the backfill of runs with one and with several attempts, with and without content.
- [x] 1.2 Add `ArtifactStore.ofRun`, records without content. Verify against PostgreSQL a report, a change set, a run without artifacts and a merged change set, which names the run and attempt 0 and is not a step.
- [x] 1.3 Add `RunTrace`, pure, with steps and totals as in decision 1. Verify in unit tests the order at equal times, two attempts, a model call without an attempt, a denied call, a refused request with and without its tool call, a shortening, a missing start, a model without a price, and the duration of a run in progress.
- [x] 1.4 Add `FindRunTraceQuery` and `GET /runs/{id}/trace`. Verify in `FirstSliceTest` each role, that services are refused, an unknown run, a trial and a proposal, and that the answer holds no arguments, results or prompts and leaves no entry in the journal; and against PostgreSQL that a run with 1,000 steps is answered within 500 ms.
- [x] 1.5 Add `GET /runs/{id}/steps/{kind}/{stepId}`. Verify in the handler test each kind, a cut text, turns that were sent again, and each reason for missing content; and in `FirstSliceTest` that every read is in the journal, that nothing is returned if it refuses the entry, and that a step of another run is not found.
- [x] 1.6 Add `GET /runs` with filters and pages. Verify against PostgreSQL each filter and purpose, equal request times, and runs that start between two pages.
- [x] 1.7 Add `GET /runs/{id}/budget` to governance. Verify a raised budget, a run before its first check, a trial and an unknown run.
- [x] 1.8 Describe traces in the README: the steps, what is missing and why, who reads them and what is recorded. Verify that `ReadmeChecksTest` passes.

## 2. The export

- [x] 2.1 Add `GET /runs/{id}/trace/export` and `docs/run-trace-1.schema.json`. Verify in `FirstSliceTest` that an export follows the schema, that the hash of each content is the one in the journal, also with a null character and text outside ASCII, that a redacted secret and a secret in the change are not in it, and one journal entry per export; and in a unit test that a second attempt is read only after the first was written.
- [x] 2.2 Describe the format in the README, with a command that checks the hashes. Verify that the command works on an export of `FirstSliceTest`.

## 3. Replays over the API

- [x] 3.1 Add `RunPurpose.REPLAY`, `run.replay_of`, `run.requested_by`, `run.start_three_way` and the events `ReplayRequested`, `ReplayStopped` and `ReplayEnded` with journal entries and the clock of transcripts. Go through every use of `RunPurpose`, `Run.trial` and of `run` by work item. Verify in `RunTest` that a replay records none of the events of a run, whatever its outcome, and in `AuditEventsTest` that no entry holds content.
- [x] 3.2 Add `ReplayStart`, pure. Verify in unit tests each of its four cases, a change set from after the run, an imported one with a three-way merge, and a run of a task and of a conflict.
- [x] 3.3 Add `RequestReplayCommand` and `POST /runs/{id}/replays`, and let the trace say whether it can be replayed from the same rule. Verify in the handler test each refusal with its reason, and against PostgreSQL that of two requests at once one is refused with the ID of the other.
- [x] 3.4 Give a replay the reports of the original from before it, and check its specification or plan against the original's. Verify in the handler tests of claiming and finishing a rework round, a later report that is left out, a requirement whose criterion is missing, and a plan for an earlier version of the specification.
- [x] 3.5 Give a replay the budget of the run that it repeats. Verify in `CheckBudgetCommandHandlerTest` a project budget, one that was raised for the work item, and that a spent replay changes neither the budget nor the cost of the work item.
- [x] 3.6 Add `POST /runs/{id}/stop`. Verify a queued and a running replay, one that ended, a run of a work item, and that the sandbox is removed and the transcript expires.
- [x] 3.7 Verify in `FirstSliceTest` that work item, usage, provenance, canary, cost of the version, delivery figures and pull request are the same before and after a replay that succeeded, failed and found defects; and in an end-to-end test that a replay of the Coder in a rework round starts from the changes and defects of that time and ends with a trace of its own.
- [x] 3.8 Describe replays in the README: what is the same, what is not, cost, stopping, and going back to the earlier release. Verify that `ReadmeChecksTest` passes.

## 4. Portal

- [x] 4.1 Add `/runs` and *Agent runs* in the navigation for operators and auditors, and the links from the runs and tasks of a work item. Verify filters in the address, paging, each purpose, that a requester sees neither entry nor links, and with axe, the keyboard and at 360 pixels.
- [x] 4.2 Add `/runs/:id` with figures and steps. Verify a run in progress that gets a step while one is selected, two attempts, an unknown attempt, a lower bound, a trial, that polling ends, and 1,000 steps.
- [x] 4.3 Add the selected step. Verify each kind, each reason for missing content, a cut text, HTML in a tool result, that nothing is asked for before a step is opened, and that an address with a step opens it.
- [x] 4.4 Add the download, the replay with its dialog, and stopping. Verify that each sends once, that a refusal shows its reason, that an auditor can download and not replay, and that both runs link to each other.
- [x] 4.5 Extend `PortalIT`: an operator opens a run from its work item, reads a denied call, downloads the trace and replays the run. Verify that it runs in `scripts/verify.sh portal`.

## 5. Final check

- [x] 5.1 Extend `UpgradeIT`: runs of the previous release have a trace after the upgrade, and one of them can be replayed.
- [x] 5.2 Update the root `AGENTS.md`, *First slice* in `docs/requirements/project-structure-and-modules.md`, and screen 06 with the list of runs in `docs/requirements/portal-screens.md`. Verify that the links lead somewhere.
- [x] 5.3 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [x] 5.4 **(owner)** Read the trace of a real run and replay it on the real factory. Verify that the steps explain what the agent did, and that the cost of the replay stayed within what the dialog said.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
