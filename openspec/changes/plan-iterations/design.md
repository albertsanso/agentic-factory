# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- A work item is created from an `Intent`, which has a requester, one repository and a text. Only the requester approves its specification, and they never approve its change.
- The Analyst gives each criterion of a specification an ID, and the Tester says per ID which tests cover it (`StageResults.specifications`). Nothing links these IDs to anything outside the work item.
- A gate belongs to a work item, a run and the digest of what the run produced. Its list, evidence, journal entries and provenance rely on that.
- A run needs a work item, except for a *trial* of an evaluation: `RunApi.requestTrial` puts another ID in its place, and the run ends with `TrialEnded`.
- An agent version produces one type of artifact. The Planner produces `plan`, which is checked against an approved specification and names a base commit.
- A sandbox holds one repository, and a run without tool calls opens none.
- `ProjectSeparation` covers paths below `/work-items/{id}` and `/gates/{id}`, not below `/projects/{key}`.
- `WorkItemDone` is recorded once: when people merge the pull request, or at once for a repository without one.
- Published workflow versions never change, and equality with their file is checked at each start.

## Goals / Non-Goals

**Goals:**

- Planning works without the agent, which only saves people work.
- Whatever holds back or defers work has a reason that the factory computed, not one that an agent wrote.
- A project that does not use requirements notices nothing.

**Non-Goals:**

- Scope-boxed iterations, which end when the scope is done. A person can end a timeboxed one early.
- Deployments, the status *verified*, signatures and the Regulated template: `sign-off-releases`.
- A requirement for the default project. That project is a rule without a row, and open to everybody.
- Proving that a test covers a criterion. It stays what the Tester says.
- Stopping agents at the budget of an iteration.
- Letting the planning agent read repositories. The Analyst and the Planner of each work item do.

## Decisions

### 1. Requirements and iterations live in work management

Two aggregates in `asf-work-management-core`, as the target structure has it, in the schema `work_management`:

```
 Project (key only)
    |
    +-- Requirement 118 --- version 1, 2, 3 --- split: slices S1, S2
    |        ^                    ^                       |
    |        | dependsOn          | commits               | becomes, at the start
    |        |                    |                       v
    +-- Iteration 14 --- Commitment (118, v3) --------> WorkItem --> specification --> tests
             |                                          (requirement, version, slice,
             +-- approvals, proposal, changes, report     criteria, iteration)
```

- `Requirement`: number, level, parent, priority, owner, and its versions with title, description, repository, dependencies and criteria. A *slice* is one future work item: ID, title, text, criteria, slices that it waits for. The split belongs to a version and says whether a person or an agent made it.
- `Iteration`: number, goal, dates, capacity, commitments, approvals, the last proposal, scope changes and the report.
- `WorkItem` gets an optional, unchangeable `RequirementLink`. Work without one is what it is today.

Numbers count per project, as one sequence would tell members of one project how much another one writes. They are assigned under a lock on a counter row of the project.

*Alternative:* a context of its own. Starting an iteration creates work items, and in one context that is one transaction.

### 2. One feature or story, one repository

A work item has one repository, so a requirement that gets work has one too. What spans several is an epic with a child for each. Epics are never committed; their status follows from their children.

*Alternative:* a repository per slice. A criterion would then be covered in one repository and open in another, and the split would decide what the requirement means.

### 3. Work items exist only once they may run

Until then a slice is part of a requirement or a scope. *Work does not start before its iteration* therefore needs no new status of a work item, no filter in lists, and nothing in the orchestrator.

`StartIterationCommand` creates the intents and work items of all slices without open dependencies, and the state of the iteration, in one transaction. The IDs derive from iteration, requirement and slice, so a repeat creates nothing. The repositories and the access of the owners are checked before, and a failure starts nothing.

A slice that waits starts when `WorkItemDone` arrives: a subscription pushes `StartDueSlicesCommand`, which asks the aggregate what is due. It waits for the slices named in its split, and for all slices of the requirements that its own depends on. Continuous flow uses the same code with a requirement in place of the iteration.

A cancelled or blocked work item leaves those behind it waiting. The iteration shows it, and a scope change replaces it.

*Alternative:* a DBOS workflow per iteration. It would wait for weeks, which no workflow here does.

### 4. The owner is the requester

The intent of a slice has the owner of the requirement as its requester, so the person who knows what is meant approves each specification, and does not approve the change. Its channel is `requirement`. Its text holds the requirement, the slice and the criteria with their IDs.

An owner who approves changes as `code-owner` cannot do so for their own requirements. That is the existing separation of duties.

### 5. Criteria are linked by their IDs

The Analyst is told to keep the IDs of the criteria that the slice serves. `FinishRunCommandHandler` reads them from `WorkItemApi`, which agent execution already uses, and refuses a specification that lacks one, as it refuses a plan that leaves out a criterion.

When a work item is done, `RecordCoverageCommand` reads its last specification with its coverage once and stores the state of each criterion in `work_management`. The status of a requirement is then computed from its own schema: backlogs need no lookup per work item.

A criterion that a new version leaves unchanged, with the same ID and text, keeps its coverage.

*Alternative:* a field `source` in the specification. It needs a new type version and a new Analyst that a person must release, and until then nothing would be linked.

### 6. Code chooses the scope, an agent advises

| Who | What |
| --- | --- |
| Agent `iteration-planner` | For each candidate: whether it serves the goal, with a reason; and a split for those that have none |
| `ScopeSelection` (pure) | Takes choices of people first, then what is carried over, then what serves the goal by priority and number; defers by dependency, review time and budget |

The reasons shown for a deferral are those of `ScopeSelection`, except for *does not serve the goal*, which is marked as the agent's. A dependency is ready if it is delivered, or in the scope and not deferred itself.

Every requirement in a scope says who chose it. What a person added or removed is a *choice* that later proposals keep, also if it exceeds the capacity; then the excess is named and the scope cannot be submitted.

A proposal is requested with the revision of the scope and applied to the latest one: only entries that the factory chose are replaced. So a person can go on while the agent works.

*Alternative:* the agent chooses. It would add up budgets, and its reasons could not be checked.

### 7. A role of its own, without tools

`iteration-planner@1.0.0` produces `scope-proposal@1.0.0`. It has no tools, so no sandbox opens. It gets the goal, what is carried over, and the candidates in the order of the backlog with their criteria, at most 40, fenced as text of people. The candidates that did not fit are named to the person.

What the schema cannot express is checked as for a plan: only candidates that were given, at most 10 slices each, every open criterion served, no circle. An invalid proposal fails the run.

*Alternative:* another version of `planner`. A version has one artifact type, and work items pin versions of that role.

### 8. A proposal is a run without a work item

`RunApi.requestProposal(runId, task)` is modelled on trials, with the released version and no base commit. An ID of the proposal takes the place of the work item, and the run ends with `ProposalEnded`. No orchestrator is involved: a subscription pushes `ApplyProposalCommand`, which reads the artifact through a new `StageResults.scopeProposal`.

The ID gets the default budgets, as a trial does. The cost is found by it and added to the iteration. Transcripts expire from the end of the run.

A run gets a `purpose` in the table beside `trial`, which stays for the previous release.

*Alternative:* a hidden work item for planning. It would appear in lists, counts and metrics, and each would need an exception.

### 9. Approvals of a scope belong to the iteration

```
              submit             approved, before closed, start
  PLANNED --------------> SUBMITTED ----------------> ACTIVE ----------------> IN_REVIEW ------> CLOSED
     ^                        |                         | ^    time over, or               each
     +------------------------+                         +-+    a person ends it            decided
       refused, or changed                          scope change
```

The iteration keeps role, person, time and digest of each decision. The digest covers goal, dates, capacity, and the version and slices of each commitment, so any edit makes approvals void. Who has a role is asked of `Projects.approverRolesOf` at the moment of the decision, as at gates. Each role needs another person.

The one who submitted can approve. The separation of duties protects code from its author; a scope is a commitment, and the overview has the product owner both plan and approve it.

`GET /scope-approvals` lists what the caller can decide, over all projects. The portal shows it with the gates and adds up the numbers.

*Alternative:* gates without a work item and a run. Evidence, provenance, separation and the pull request text would each need a second case, and dashboards count the two apart anyway.

### 10. Settings of definitions and projects

```yaml
# In a workflow definition, optional
iterations:
  required: false
  scope-approvers: [product-owner]
  change-approvers: [product-owner]    # those of the scope if left out
```

Null for versions from before, so these stay equal to their files. `WorkflowInterpreter` does not read it. `standard@1.1.0` has this block and is otherwise 1.0.0. No shipped version requires iterations yet; a definition in the tests does.

A new version is needed, and projects on `standard@1.0.0` keep it. An installation with `ASF_WORKFLOW=standard` gets 1.1.0 for new work of the default project, which has the same stages.

```json
"iterations": { "mode": "timeboxed", "weeks": 2, "reviewHours": 60, "agentBudgetUsd": 800,
                "reviewMinutesPerWorkItem": 180, "costPerWorkItemUsd": 40 }
```

These are settings of `Project`, checked by `ProjectChecks` with the step *iterations*. On `PUT` without the block the project keeps what it has, so that a client from before changes nothing.

`costPerWorkItemUsd` defaults to the budget of a work item, which the cost can hardly exceed. The page shows the median of the last 20 finished work items of the project beside it. Capacity and both amounts are copied into an iteration when it is planned and can be changed there.

### 11. The workflow version is fixed while an iteration runs

`ChangeProjectCommandHandler` asks a new `IterationApi` of work management for an iteration that is active or in review, and refuses another workflow version or mode with its end. If both happen at the same moment nothing breaks: the iteration stored the version when it started, and its slices use that one.

This is a new dependency of `asf-project-workflow-core` on `asf-work-management-api`. Work management uses `asf-project-workflow-api`, so the modules have no cycle; the beans are injected with `@Lazy`, as elsewhere.

### 12. Scope changes

A change is a proposal inside an active iteration: commit a requirement or a new version, or take one out. `ImpactAnalysis` is pure and computed again on every read:

- criteria that are new, changed or gone;
- work items that serve them, with their state, and the tests that the Tester named for them;
- the slices to add, and what they use of the capacity.

The person says for each affected work item that is not done whether it goes on or is cancelled. Submitting stores a digest over the change and the states that it relies on. The last approval applies everything in one transaction: commitments, new work items, cancellations through `WorkItem.cancel`. If a state has changed, it is refused with the new analysis.

A work item that goes on keeps the old version. Its coverage counts for the criteria that are the same in both.

*Alternative:* the Analyst does the analysis, as the overview says. Which work serves a criterion is stored, so a model could only be wrong about it.

### 13. The end of an iteration

`IterationSweep` moves active iterations whose time is over into review, every minute. Running work goes on and slices that wait no longer start.

The report is computed while in review and stored as a document at closing. Each unfinished requirement needs a decision:

| Decision | Requirement | Its work items |
| --- | --- | --- |
| Carry over | First in the next plan, marked, with its open criteria and the slices that are not done | Go on, and count in the next iteration from then on |
| Return | In the backlog | Those not done are cancelled, which closes their pull requests |

The cost of a work item counts from the moment it joined the iteration, so that nothing is counted twice.

Open findings are those of `VerificationRecords` that nobody accepted, and those of the agents' last reports, for the work items of the iteration.

### 14. Urgent work

`POST /intents` gets an optional `urgentReason`. `SubmitIntentCommandHandler` asks for it where `ProjectView` says that iterations are required, and stores it with the intent. Elsewhere it is optional and stored too. The report lists work items that were submitted to the project during the iteration and have no requirement.

### 15. API and separation

| Call | Who |
| --- | --- |
| `GET`, `POST /projects/{key}/requirements`; `GET`, `PATCH /projects/{key}/requirements/{number}` | read: everybody with access; write: requesters and operators with access |
| `POST .../requirements/{number}/versions`, `PUT .../versions/{version}/split`, `POST .../requirements/{number}/start` | as write |
| `GET`, `POST /projects/{key}/iterations`; `GET`, `PUT .../iterations/{number}` | as above |
| `POST .../iterations/{number}/proposals`, `/submit`, `/start`, `/end`, `/close`, `/changes` | as write |
| `POST .../iterations/{number}/approve`, `/refuse`, and the same below `/changes/{id}` | who has the role in the project; 409 for another digest |
| `GET /scope-approvals` | everybody, for what they can decide |

`ProjectSeparation` covers everything below `/projects/{key}/` too, by giving the controller a key that no project can have, and `SeparationTest` learns that path. `/projects/{key}` itself keeps its own check.

Changes name the revision that was read, as for projects.

## Risks / Trade-offs

- [The number of work items is a weak measure of effort] → It is the one that the mockup uses. The report compares estimate and result, and the amounts are settings of the project.
- [The Tester's word decides whether a requirement is delivered] → Shown as such, with the tests by name. People who disagree write a new version.
- [A criterion that no test can cover keeps a requirement open] → It is named at closing, where people return the requirement or write a version without that criterion.
- [An iteration starts many runs at once] → The queue is first come, first served, so other projects wait. The README says to add workers. Dependencies between slices spread the start.
- [One owner gets many specifications to approve on the first day] → Seen in the capacity as review time. The owner can be changed per requirement before the start.
- [Slices of one requirement change the same code and conflict] → The prompt asks to make such slices wait for each other, and conflicts return to the Coder as today.
- [Repositories without pull requests: a slice that waits starts from a commit without the change before it] → `WorkItemDone` means only a patch there. The page of the iteration says so for such a repository.
- [The change is large] → Each group of tasks can be merged alone, and up to group 4 it is useful without iterations.

## Migration Plan

1. Deploy the control plane; the other processes need no change. Migrations add tables and nullable columns. Projects have continuous flow.
2. The first start publishes `scope-proposal@1.0.0`, `iteration-planner@1.0.0`, released as the first of its role, and `standard@1.1.0`.
3. To use iterations: give somebody the approver role that the workflow names, choose the version and the mode in the project, and write requirements.

To go back: close the active iteration, let projects choose a workflow version without `iterations`, and wait until no proposal runs. The previous release ignores the tables and columns; work items of requirements finish as ordinary ones, and slices that wait do not start.
