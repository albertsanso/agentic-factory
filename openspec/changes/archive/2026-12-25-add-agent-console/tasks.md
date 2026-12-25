# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. A new endpoint needs a rule in `SecurityConfiguration`, a row in `FirstSliceTest` and a reason in `SeparationTest`; a new answer that the portal reads needs its example and a row in `PortalExamplesTest`. Each group leaves `scripts/verify.sh all` green and can be merged alone.

## 1. Publishing over the API

- [x] 1.1 Move the check of one definition out of `AgentCatalogue` into `AgentDefinitionCheck`, and refuse a new folder whose last number is 1000 or more. Verify that the tests of `AgentCatalogue` pass unchanged, and in `PublishAgentVersionsCommandHandlerTest` that such a folder is refused by name, while one that is already published starts.
- [x] 1.2 Add `ToolScope`, pure, as in decision 3. Verify in unit tests: a new tool, fewer tools, the tools of two versions combined, and a base that waits, was declined or was approved.
- [x] 1.3 Add the migration `V23__agent_console.sql` with the columns of `agent_version`, and `PublishAgentVersionCommand` with its handler and the event `AgentVersionPublished`. Verify in the handler test each refusal with its reason (unknown base, blank and too long prompt, model without a price, effort, tool, limits, equal to a published version), that rules, report type and `changes` come from the base, and the numbers `1.3.1000` and `1.3.1001`; and against PostgreSQL that two at once get two numbers and that the control plane restarts with a released portal version and with a folder `1.3.1` next to it.
- [x] 1.4 Add `ApproveAgentVersionCommand` and `DeclineAgentVersionCommand` with their events. Let `ReleaseRule`, `RequestEvaluationCommandHandler` and `RequestTrialCommandHandler` refuse a version that waits or was declined. Verify the publisher, a second decision, a decline without a reason, and against PostgreSQL that of an approval and a decline at once one is refused.
- [x] 1.5 Add `POST /agent-version-checks`, `POST /agents/{role}/versions`, `approve`, `decline` and `GET /agents/{role}/versions/{version}`, `approval` in `GET /agents`, and the journal entries. Verify in `FirstSliceTest` each status, each role and that services are refused; that a check stores nothing; and in `AuditEventsTest` that no entry holds a prompt or a reason.
- [x] 1.6 Verify in `EvaluationIT` that a version published over the API is evaluated and released, and that the next run gets its prompt without a restart of any process.
- [x] 1.7 Describe publishing without a folder in the README: what can be changed, the numbers, the second person, making a folder from a version, backups, upgrade and going back. Verify that `ReadmeChecksTest` passes.

## 2. Figures of versions

- [x] 2.1 Generalise the query of `AgentCanaries.figures` to the pins of a version and period. Verify that the existing tests of the canary figures pass unchanged, and against PostgreSQL that trials, other roles and older runs are left out and that a call without a price makes the cost a lower bound.
- [x] 2.2 Add `AgentEvaluations.score`. Verify no suite, no complete evaluation, two evaluations of which the later counts, and trials that were not graded.
- [x] 2.3 Add `GET /agent-versions` and `GET /agents/{role}` with what the caller may do. Verify in handler tests that each refusal has the text of `ReleaseRule` or of the evaluation, that an auditor gets no action, and the reasons for missing values: no suite, not evaluated, no work yet, a role without work items.

## 3. Comparison and decisions

- [x] 3.1 Add the migration `V24__run_ended_at.sql` with `run.ended_at` and `agent_canary.ready_at`, and store the end of every run. Verify against PostgreSQL success, defects, failure, cancellation and a lost last attempt, and that a repeated report does not move it.
- [x] 3.2 Add lookups by work item to `WorkHistory`: when it ended, and its rework rounds. Verify against PostgreSQL several rounds, a work item without any, one from before the journal, and an empty list.
- [x] 3.3 Add `WorkOutcomes` to `asf-work-management-api`, served from `EndedChanges` and `DeliveryFigures`. Verify that a work item counts as accepted here exactly if it does in `GET /delivery-figures/work-items`, for each reason and the unknown case, and that each context is asked once for 100 work items.
- [x] 3.4 Add the comparison as a pure `CanaryComparison` with its query and endpoint. Verify in unit tests both sides at and below the minimum, no baseline, no run times and a lower bound; and against PostgreSQL the choice of the baseline: another repository, before the 90 days, another version, a release during the canary, and open work.
- [x] 3.5 Let `JudgeCanariesCommand` note `ready_at`, and add `GET /agent-decisions`. Verify a canary below and at the minimum, one that fell back 6 and 8 days ago, one followed by a release or another canary, the publisher of a waiting version, and that requesters and auditors are refused.
- [x] 3.6 Describe the figures and the comparison in the README, with what they cannot show. Verify that `ReadmeChecksTest` passes and that every endpoint named exists.

## 4. Portal: seeing

- [x] 4.1 Add `/agents` with the table, and *Agents* in the navigation for operators and auditors. Verify with the tests of the pages each missing value in words, a lower bound, a requester who opens the address, and with axe, the keyboard and at 360 pixels.
- [x] 4.2 Add `/agents/:role` with versions, evaluations, releases and canaries, for reading. Verify a failed evaluation with its suite and tasks, one that runs, a version from a folder and one from the portal, and an auditor, who sees no action.
- [x] 4.3 Add the difference of two texts by line, and `/agents/:role/compare`. Verify in unit tests added, removed and changed lines, equal texts, an empty one and 5,000 lines within one second; and that a prompt with HTML is shown as text.
- [x] 4.4 Show the comparison of a canary. Verify too few results, enough, no baseline and open work, and that no value is marked as better or worse.
- [x] 4.5 Add `GET /agent-decisions` to *Needs you*, for operators only. Verify each kind, the order among gates and blocked work, that a requester's portal does not ask for it, and that the rest of the list is shown if it fails.

## 5. Portal: deciding

- [x] 5.1 Add evaluations (start with a limit, stop), canaries (start with repositories and limit, withdraw with a reason), releases and going back, each with what it does to new work and to work in progress. Verify that each sends once, each refusal is shown with the state loaded again, and that a role without a suite asks for a reason and says that nothing tested the version.
- [x] 5.2 Add the form for a new version with its check before publishing. Verify the difference, the number, an additional tool with the second person, a problem at its field, that a refusal keeps the text, and the question before leaving with changes.
- [x] 5.3 Add approving and declining. Verify that the publisher sees why they cannot approve, and that the additional tools and the difference are shown to the one who decides.
- [x] 5.4 Extend `PortalIT`: an operator publishes a version of a role without a suite, starts a canary, sees it under *Needs you* once enough work ended, with `min-work-items` of 1, and releases it; the next work item uses it. A second operator approves a version with an additional tool. Verify that it runs in `scripts/verify.sh portal`.

## 6. Final check

- [x] 6.1 Extend `UpgradeIT`: versions and canaries of the previous release are shown after the upgrade as from folders, with missing run times named.
- [x] 6.2 Update the root `AGENTS.md`, *First slice* in `docs/requirements/project-structure-and-modules.md`, and screens 01 and 08 in `docs/requirements/portal-screens.md`. Verify that the links lead somewhere.
- [x] 6.3 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [ ] 6.4 **(owner)** Publish a version with a small change of a prompt on the real factory, and compare the table with the usage of a few work items. Verify that the figures mean what the owner expects.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
