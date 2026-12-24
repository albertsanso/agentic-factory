# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. A new endpoint needs a rule in `SecurityConfiguration` and a row in `FirstSliceTest`. Each group leaves `scripts/verify.sh all` green and can be merged alone: projects have continuous flow until group 4 lets them choose iterations.

## 1. Requirements and backlog

- [x] 1.1 Add the aggregate `Requirement` with versions, criteria, priority, owner, parent, dependencies and split, its events, repository port and tables. Verify in `RequirementTest` a repeated criterion ID, a circle of dependencies, an epic with a repository, an outdated version, and each refused split of the spec; and on PostgreSQL that two writers at once get different numbers and that numbers of one project do not depend on another.
- [x] 1.2 Cover everything below `/projects/{key}/` in `ProjectSeparation`. Verify in `FirstSliceTest` that an outsider gets the same status and body as for an unknown project on each path and method, and in `SeparationTest` that `/projects/{key}` still needs its own reason.
- [x] 1.3 Add the calls for requirements and the backlog. Verify in `FirstSliceTest` each status code and role, the order with and without priorities, the default project, and an owner without access.
- [x] 1.4 Record the events of requirements in the journal. Verify in `AuditEventsTest` and `AuditJournalTest` that no title, description or criterion is in an entry.

## 2. Work of requirements

- [x] 2.1 Store the optional `RequirementLink` with a work item and show it in `WorkItemView`, the answers and the provenance. Verify that rows and inserts of the previous release have none and behave as before.
- [x] 2.2 Add `StartRequirementCommand` and `StartDueSlicesCommand` with the subscription to `WorkItemDone`. Verify in handler tests and on PostgreSQL:
  - all first slices are created or none, and a repeated command or event creates nothing;
  - a slice waits for those that it names, also when two of them are done at the same moment;
  - a cancelled one leaves those behind it waiting;
  - a workflow without a specification stage and an unknown repository are refused.
- [x] 2.3 Compose the text of the intent, with the criteria and their IDs. Verify that text of a requirement that looks like the end of a fence stays inside.
- [x] 2.4 Refuse a specification that lacks an ID of the requirement. Verify in `FinishRunCommandHandlerTest` a missing, a further and a renamed ID, and that work without a requirement is judged as before.
- [x] 2.5 Record the coverage when a work item is done, and compute the status of requirements and epics. Verify in unit tests each status, two of four criteria, a criterion that two work items serve, and a new version that keeps three criteria; and that a repeated event changes nothing.
- [x] 2.6 Teach `FakeClaude` to keep the IDs, and add `RequirementsIT`: a requirement with two slices, the second waiting for the first, is delivered through two merged pull requests. Verify that the second starts from a commit with the change of the first, and that the requirement is delivered.
- [x] 2.7 Describe requirements in the README, with commands to run. Verify with `ReadmeChecksTest`, and run the commands as written.

## 3. Requirements in the portal

- [x] 3.1 Add the backlog and the page of a requirement, and name the requirement on the page of a work item. Verify in the tests of the pages for a member, an auditor and an empty backlog, with axe, the keyboard and at 360 pixels, and the examples with `PortalExamplesTest`.
- [x] 3.2 Add writing, changing, prioritising, splitting and starting. Verify an outdated version, a refused split at its criterion, a double click on start, and that work that keeps the old version is named before saving.

## 4. Settings of iterations

- [x] 4.1 Read `iterations` in workflow definitions, store it in nullable columns and pass it in `CompiledWorkflow`. Verify in `WorkflowFilesTest`, `WorkflowCatalogueTest` and `WorkflowPublicationTest` each scenario of `workflow-definitions`, and that versions published before are unchanged.
- [x] 4.2 Add the settings to `Project`, `ProjectChecks`, `ProjectView`, the API and the events, and the fifth step to the setup and the change form. Verify in `ProjectChecksTest` a template that requires iterations, a role that nobody has, and amounts of zero; in `FirstSliceTest` that `PUT` without the block keeps the settings; and in the tests of the pages a draft from before the step existed.
- [x] 4.3 Ship `config/workflows/standard-1.1.0.yaml`. Verify in `WorkflowInterpreterTest` that it decides as 1.0.0 does.
- [x] 4.4 Ask for `urgentReason` where iterations are required, store it, and show it with the work item and in the form for intents. Verify in `SubmitIntentCommandHandlerTest` each scenario of `intent-intake`, and that reviews and requests for tests need none.

## 5. Planning and running an iteration by hand

- [x] 5.1 Add the aggregate `Iteration` with goal, capacity, commitments and choices, its tables, and at most one planned and one active or in review per project, held by the database too. Verify in `IterationTest` and on PostgreSQL, for two writers at once.
- [x] 5.2 Add the use of the capacity, submitting, approving and refusing by role and digest. Verify each scenario of *Iterations have an agreed scope*, one person with two roles, an approver who lost the role, and the submitter as approver.
- [x] 5.3 Start an iteration: work items in one transaction, the pinned workflow version, waiting slices across requirements. Verify that a failure at the last slice starts nothing, that a repeated start creates nothing, and that an owner without access is named.
- [x] 5.4 Add `IterationApi`, and refuse another workflow version or mode during an iteration. Verify in `ProjectSetupTest` active, in review, planned and closed, and that other settings can change.
- [x] 5.5 Add the calls, `GET /scope-approvals` and the journal entries. Verify in `FirstSliceTest`, `SeparationTest` and `AuditJournalTest`.
- [x] 5.6 Add the page of an iteration with backlog, scope and capacity, and the scopes among the approvals with their number. Verify a scope over the capacity, a scope that changes while it is read, and a user who may not approve.

## 6. The end of an iteration

- [x] 6.1 Add `IterationSweep` and ending by a person. Verify that a slice that becomes due at the same moment either starts before the end or not at all, and that running work goes on.
- [x] 6.2 Compute the report. Verify in unit tests each figure of the spec, a carried-over work item whose earlier cost is not counted, a model without a price, unplanned work, and a work item without a verification.
- [x] 6.3 Close with a decision for each unfinished requirement, and store the report. Verify a missing decision, that a returned requirement cancels its work, that a carried-over one keeps it and opens the next plan with its open criteria only, and that a closed report does not change when a pull request is merged later.
- [x] 6.4 Add the report and closing to the portal. Verify that the work items and pull requests that a decision ends are named before it is sent.
- [x] 6.5 Add `IterationsIT`: plan, approve, start, one requirement delivered and one unfinished, end, carry over, start the next. Verify the report, and that no work started before the approval.

## 7. Scope changes

- [x] 7.1 Add `ImpactAnalysis`. Verify in unit tests a new, a changed, a removed and an unchanged criterion, work items in each state, and the tests that it names.
- [x] 7.2 Add scope changes: submit, approve, refuse, apply. Verify each scenario of *Scope changes are controlled*, a work item that finishes between submission and approval, and on PostgreSQL that a failure applies nothing.
- [x] 7.3 Add them to the page of the iteration and to the approvals. Verify that the old version is shown as the one that applies until then, and extend `IterationsIT` by a change that cancels one work item and adds one.

## 8. Proposals by an agent

- [x] 8.1 Add `requestProposal`, `purpose` and `ProposalEnded`. Verify that such a run is in no list, count or metric of work items, that its transcript expires, that its budgets apply, and that a second attempt works; and that trials are unchanged.
- [x] 8.2 Add `scope-proposal@1.0.0` with the rules that its schema cannot express, and `iteration-planner@1.0.0`. Verify in `FinishRunCommandHandlerTest` an unknown requirement, a criterion left out, 11 slices and a circle; in `AgentFilesTest` that an agent without tools is accepted; and with the real worker process and `FakeClaude` that no sandbox opens.
- [x] 8.3 Add `ScopeSelection`. Verify in unit tests the order, each reason, a dependency that is deferred itself, choices of people that exceed the capacity, and the same answer for the same input.
- [x] 8.4 Request and apply proposals. Verify a change of the scope while the agent works, a split made by a person, a failed run, a second request while one runs, a late result for a submitted scope, and more than 40 candidates.
- [x] 8.5 Add asking for a proposal and its reasons to the portal, with what the agent wrote marked as such. Verify a running and a failed proposal, and extend `IterationsIT` by planning again after a person removed a requirement.

## 9. Final check

- [x] 9.1 Extend `UpgradeIT`: a project from before has continuous flow, its work in flight finishes with unchanged steps, and it can start an iteration afterwards. Extend `RecoveryIT`: kill the control plane while an iteration starts, and verify that every slice has one work item.
- [x] 9.2 Describe iterations in the README: settings, roles, urgent work, workers, upgrading and going back. Update the root `AGENTS.md`, *First slice* in `docs/requirements/project-structure-and-modules.md`, and in `docs/requirements/portal-screens.md` that *Verified* and deployments wait for `sign-off-releases`. Verify that `ReadmeChecksTest` passes.
- [x] 9.3 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [x] 9.4 **(owner)** Plan and run one short iteration for a real project with real Claude, which is billed. Verify that the proposed splits are sensible, and set the amounts per work item from its report.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
