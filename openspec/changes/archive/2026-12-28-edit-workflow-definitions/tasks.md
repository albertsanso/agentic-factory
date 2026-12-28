# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. A new endpoint needs a rule in `SecurityConfiguration`, a row in `FirstSliceTest` and a reason in `SeparationTest`; a new answer that the portal reads needs its example and a row in `PortalExamplesTest`. Each group leaves `scripts/verify.sh all` green and can be merged alone.

## 1. Rules for files and drafts

- [x] 1.1 Move the rules that need the agents out of `WorkflowCatalogue` into `WorkflowDefinitionCheck`, with the stage in each problem, and refuse a new file whose last number is 1000 or more. Verify that `WorkflowCatalogueTest` passes unchanged, and in `PublishWorkflowsCommandHandlerTest` that such a file is refused by name while one that is already published starts.
- [x] 1.2 Add `ChoosableVersions` as in decision 3, and let `TemplateReader`, `ProjectChecks` and `ProjectReader` ask it. Verify with their existing tests that nothing changes for files, and in unit tests a portal version, a retired one and one whose role is gone, each with its reason.
- [x] 1.3 Write definitions as text next to `WorkflowFiles`, behind a port. Verify that every file in `config/workflows`, written and read again, gives an equal definition and description.

## 2. The walk

- [x] 2.1 Add `WorkflowWalk` and `WalkWorkflowQuery` to `asf-orchestrator-core`, as in decision 4. Verify in unit tests a Coder after the checks, an approval before a stage that changes code, a gate that returns to an earlier stage, rounds that are used up, feedback from the pull request, a stage with tasks, who is asked at each tier, and the most runs.
- [x] 2.2 Verify that every version in `config/workflows` that results in a change passes for each class of the shipped policy that can choose it, and that a draft with 20 stages and 10 rounds takes less than one second.
- [x] 2.3 Add the port `WorkflowWalks` to `asf-project-workflow-core`, and implement it in the control plane through the query bus. Verify that the ArchUnit rules and the Enforcer pass.

## 3. Drafts over the API

- [x] 3.1 Add `V9__workflow_drafts.sql`, `WorkflowDraft` with its repository, and the use cases to save, find, list and delete one. Verify in unit tests the limits, a base that results in a review, a name that another workflow has; and against PostgreSQL that of two saves with one revision the second is refused.
- [x] 3.2 Add `ControlDifference`, pure, as in decision 6. Verify each kind of less control, each kind that is stricter, a stage that was only renamed or moved without effect, and both at once.
- [x] 3.3 Add the check of a draft: number, problem, demands with their source, violations for the policy and the class of each project to move, difference, and whether each project fits. Verify each scenario of *Mandatory gates are locked* and *Drafts are checked before publishing*, and that nothing is stored.
- [x] 3.4 Add the endpoints for drafts and the check of decision 9. Verify in `FirstSliceTest` each status and role, and that services are refused.

## 4. Publishing

- [x] 4.1 Add `PublishWorkflowDraftCommand`, `WorkflowPublications` and the event `WorkflowVersionPublished`, as in decision 7. Verify in the handler test each refusal with its reason, and that the checks run again; and against PostgreSQL the numbers `2.0.1000` and `2.0.1001` for two at once, and that a project that changed meanwhile leaves no version, no event and the draft.
- [x] 4.2 Add the version that waits to `Project`, `Projects.settleWorkflow`, its call after `IterationClosed` and in `StartIterationCommandHandler`, as in decision 8. Verify closing and starting at once, a repeated event, a project that no longer fits, and that a change of the workflow by an operator or another publication replaces the version that waits.
- [x] 4.3 Add retiring, with `WorkflowVersionRetired`. Verify a version from a file, one that projects follow, one that waits for a project, and that a draft equal to a retired version can be published.
- [x] 4.4 Add the remaining endpoints, the origin in `GET /workflow-templates`, and the journal entries. Verify in `FirstSliceTest` each status and role, that a requester sees no person or reason in the templates, and in `AuditEventsTest` the changed settings and that no entry holds a reason, title or use.
- [x] 4.5 Verify in `WorkflowVersionsIT`, without a restart in between: a project moves to a published version with one more gate, its next work item waits there, a work item that runs finishes with the old version, and the default project keeps its version. Then restart, and verify that the project still follows it.
- [x] 4.6 Verify in `IterationsIT` that a version published during an iteration applies to the next one.

## 5. Recent work

- [x] 5.1 Add the three lookups of decision 5 to the `api` of work management, governance and agent execution. Verify each against PostgreSQL: another workflow, open work, work older than 90 days, more than 100, trials and replays left out, a call without a price, and one query for 100 work items.
- [x] 5.2 Add the comparison, pure, and to the check of a draft. Verify less scrutiny, more, a work item that would have been blocked, an additional and a removed stage in the estimate, a role without work, a work item without an assessment, and no work at all.

## 6. Portal

- [x] 6.1 Add `/workflows` and `/workflows/:name/:version`, with *Workflows* in the navigation for operators and auditors. Verify versions from files and from the portal, a retired one, a requester who opens the address, and with axe, the keyboard and at 360 pixels.
- [x] 6.2 Add the editor: stages, settings of a stage, text, projects. Verify adding, moving and removing with the keyboard, what is locked with its source, a refused save that keeps the entries, and the question before leaving with changes.
- [x] 6.3 Show the checks and recent work. Verify a problem at its stage, a violation with its way, a lower bound, no work yet, and that the words say that it is computed.
- [x] 6.4 Add publishing and retiring. Verify that the dialog names the difference, each project with when it moves, what running work does and that `security` is needed; that an operator without it sees why they cannot; and that a refusal loads the state again.
- [x] 6.5 Extend `PortalIT`: an operator starts a draft from `simple@2.0.0`, adds a gate, publishes it for a project, and the next work item shows the new version. Verify that it runs in `scripts/verify.sh portal`.

## 7. Final check

- [x] 7.1 Extend `UpgradeIT`: after going back to the previous release, a project on a portal version still takes an intent and finishes it.
- [x] 7.2 Describe it in the README under *Change the workflow*: drafts, what the checks show and cannot show, numbers, who may publish, projects and iterations, retiring, making a file of a version, backups, upgrade and going back. Verify that `ReadmeChecksTest` passes.
- [x] 7.3 Update the root `AGENTS.md`, *First slice* in `docs/requirements/project-structure-and-modules.md`, and screen 03 with its contradictions in `docs/requirements/portal-screens.md`. Verify that the links lead somewhere.
- [x] 7.4 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [x] 7.5 **(owner)** Publish a version with one change for a real project, and compare what the check said with its first work items.

  Done on 2026-12-28 with project `demo` (`demo-app-1`, risk class `low`) and policy `1.1.0`. `simple@2.0.1000` asks `code-owner` from tier 1 instead of tier 2.

  | Work item | Tier | Asked | Cost | State when recorded |
  | --- | --- | --- | --- | --- |
  | A sentence in the README | 0 | the requester, about the specification | $1.22 | pull request open |
  | An error message in a script | 2 | the requester, then `code-owner` | $1.21 | waiting for `code-owner` |

  - Who was asked is what the check said for these tiers.
  - The change never came into play: neither work item had tier 1, and policy `1.1.0` gives it only when an agent rates a change so. `simple@2.0.0` would have asked the same people, as the comparison with recent work said of the two earlier work items.
  - The check estimated $0.62 for a work item. Both cost about twice that, with four runs of `test` each, while the scanner image was not set and the checks could not run. Without the three extra runs, each would be about $0.70 (computed, not observed).

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
