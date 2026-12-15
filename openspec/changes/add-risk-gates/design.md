# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- Each event starts a short workflow that performs one transition and ends. The target structure already plans gates this way: `GateRequested` ends the wait for a run, `GateDecided` starts the next transition.
- A work item waits for one run. Every transition names the run whose outcome caused it (`after`), and the work item ignores it if it waits for another. That makes late and repeated events harmless.
- The control plane collects the patch from the sandbox itself (`FinishRunCommandHandler`), with `--no-renames`, so a moved file shows as one deleted and one added. The patch holds all changes of the work item against its base commit.
- `asf-governance` holds only budgets and has no `-adapter-api`. Its core may use the `api` of agent execution, work management and project workflow.
- The requester of an intent is the authenticated user and is stored with the intent, but `WorkItemView` does not have it.
- An API user has one role. `ApiUsers` and `WorkflowFiles` refuse keys they do not know.
- All end-to-end tests, and the smoke test, expect `DONE` after the Tester.

## Goals / Non-Goals

**Goals:**

- The tier is decided in the control plane, from what was collected.
- Governance decides when a gate passes, the interpreter what follows, and the work item whether it still applies.
- A definition cannot by accident ask fewer people at a higher tier.

**Non-Goals:**

- A general policy engine. The rules are plain data that `manage-policies-as-code` can replace.
- Gates about anything other than the collected change. Gates for specifications or releases come with their changes.

## Decisions

### The tier is assessed after every stage that succeeds

`GateApi` in `asf-governance-api`, for the orchestrator, has `assess(WorkItemId, RunId)`, `open(...)` and `withdraw(WorkItemId)`. `GateApiAdapter` in the new `asf-governance-adapter-api` serves it through the buses. `stageSucceeded` calls `assess` in a step of its own, which returns the tier. The assessment is stored under the run ID, so a repeated step returns the first result.

This also happens for stages without a gate. One step per stage is cheap, and the tier is then visible for all work, also under `simple@1.0.0`.

`RiskTier` (0 to 3) goes into `asf-platform-kernel`, as planned in the target structure, because governance, project workflow and agent execution have it in their contracts.

Alternative: **assess when the diff is collected, in agent execution.** It would put governance rules into the context that is judged by them.

### Rules are data in `config/risk.yaml`

```yaml
default-tier: 2
large-change: { lines: 500, tier: 2 }
rules:
  - { name: documentation, tier: 0, paths: ["**/*.md", "docs/**"] }
  - { name: tests, tier: 0, paths: ["**/src/test/**"] }
  - { name: ci, tier: 3, paths: [".github/**", "**/Jenkinsfile", "**/.gitlab-ci.yml"] }
```

A file gets the highest tier of the rules that match it, or the default. The change gets the highest tier of its files, and at least that of `large-change` if added and removed lines exceed `lines`. Order has no meaning, so no rule can hide another: `AGENTS.md` matches documentation and the rule for agent instructions, and gets 3.

The shipped file has tier 3 for CI, infrastructure (Dockerfiles, Compose, Terraform, Kubernetes), policy and ownership files (`CODEOWNERS`, `config/**`), instructions for agents (`AGENTS.md`, `CLAUDE.md`, `.claude/**`), database migrations, and paths that name authentication, security or payments. Dependency files such as `pom.xml` stay at the default. The overview puts dependency patches at tier 1, but a path does not tell a patch from a new dependency.

Patterns follow `.gitignore` in that `**/` also matches no directory, and ignore upper and lower case. Java's `PathMatcher` does neither, so `asf-governance-core` translates patterns to regular expressions itself.

The control plane reads the file at startup from `ASF_RISK_FILE` and does not start with an invalid or missing one. "Change type" in the overview is for now the kind of file; types of work items arrive with intake.

Alternative: **tier 1 as the default, tier 2 for large changes.** Fewer approvals, but a small risky edit outside the listed paths would pass. The owner chose tier 2.

### Paths come from the patch

`asf-governance-core` reads the paths, deletions, binary files and line counts from the patch that is also what people approve. Because renames are off, both names in `diff --git a/x b/x` are equal, which makes even paths with spaces clear; quoted paths are decoded as Git encodes them. Content lines always start with a space, `+`, `-` or `\`, so content cannot imitate a header. A patch that does not parse completely is tier 3.

A file that is not an ordinary one (symbolic link, submodule) gets at least the default tier, whatever its path: a link under `docs/` can point to anything.

This answers the open question of `govern-tool-calls`: the check of the collected changes for protected paths is here, and it raises the tier instead of refusing the change.

Alternative: **let the sandbox report `git diff --numstat`.** A second source that could differ from the approved patch, and a change of the execution contract.

### Agents raise the tier in their answer

The answer format gets `risk_tier` (`"none"`, 1, 2 or 3) and `risk_reason`. `RunResult.Succeeded` and `DefectsFound` carry it as an optional claim, which agent execution stores with the run. Governance takes the highest claim of all finished runs of the work item, so it can only go up. Claims of earlier runs are kept even if the code that caused them is gone; an extra approval is the cheap error here.

A claim above the computed tier is a reason in the assessment and needs attention in the evidence. A lower one has no effect. Both prompts say when to raise the tier. A claim without a reason makes the answer unusable, as defects without findings do.

### A gate is part of a stage

```yaml
  - id: test
    agent: tester
    rework: { stage: implement, max-rounds: 3 }
    gate:
      return-to: implement
      approvers:
        code-owner: 2
        security: 3
```

Each role has the lowest tier from which it is required. A higher tier then always asks at least the same roles. With a list per tier, a forgotten tier 3 would ask nobody. `return-to` is the stage itself or an earlier one, because the stage before the gate is often not the one that produced what is rejected.

Version 1.1.0 of `simple` is a new file; that of 1.0.0 stays. `project_workflow` gets `V2` with the gate columns on `workflow_stage` and a table for the approvers.

### The interpreter decides, with the tier as input

`Trigger.StageSucceeded` gets the tier, read in a step before the decision, as for the rework rounds. For a stage whose gate requires roles at that tier, the answer is the new `Action.OpenGate(stage, roles)`; otherwise it is what follows today. `Trigger.GateDecided(stage, approved)` leads to what follows the stage, or to the new `Action.ReturnForChanges(stage)`.

The workflow performs `OpenGate` in two steps, like `enterStage` and `requestRun`:

1. `awaitApproval(workItem, run)` sets the status and returns whether the gate may open: not if the work item is cancelled or done, waits for another run, or is blocked.
2. `open` stores the gate under the event ID, so a repetition opens none. Afterwards it reads the work item again, and withdraws the gate if a cancel came in between.

The `cancelled` workflow also withdraws the open gate.

### Governance owns the gate

The aggregate `Gate` has the work item, stage, run, requester, tier, required roles, the digest of the change, the evidence and its decisions. Its status is `OPEN`, `APPROVED`, `CHANGES_REQUESTED` or `WITHDRAWN`. The last missing approval, or the first request for changes, closes it and records `GateDecided(gateId, workItemId, stage, runId, approved, approver, comment)`, in one transaction with the row locked. So two simultaneous approvals lead to one event. `GateRequested` is recorded when it opens; nobody subscribes until `add-chat-notifications`.

Decisions are only ever inserted. A database trigger in the schema `governance` refuses updates and deletions of them, so that also a bug or a manual statement does not change the record unnoticed. Whoever administers the database can remove the trigger; stronger evidence belongs to `record-audit-trail`.

`runId` is the run that the work item still waits for. `GateDecided` names it as `after`, so the existing check in `enterStage` and `complete` covers late and repeated decisions without a second mechanism.

Alternative: **gates in work management.** Fewer calls, but approvals, risk and evidence would have to move when policies and the audit trail come.

### Waiting is a status of the work item

`WorkItemStatus` gets `AWAITING_APPROVAL`, and `WorkItem` remembers that it awaits approval also while it is paused, so that `resume` returns to the right status. `pause` is allowed in the new status, `cancel` works as it is, and `answer` and `retry` refuse it as they refuse everything that is not blocked.

`requestChanges` works like `enterStage` for the return stage, and also adds the comment and sets the rework rounds to 0, once, when the work item takes on the new run. During a pause the stage becomes due, as usual.

The comment is stored as a `Clarification` with a new kind, because it has the same life: it reaches every later run, in order with the answers. `ComposeInstructionsQueryHandler` introduces it as what a reviewer asked to change, not as the answer to a block. Person-requested returns have no limit of their own; a person decides each time, and the budget of the work item still applies.

### Which change was approved

A change is identified by the SHA-256 of its base commit and patch, computed by `CodeChange.digest()`. `GET /work-items/{id}/changes` returns it in the header `X-Change-Digest`. A decision must repeat it, otherwise it gets 409. So an approver cannot approve something they did not fetch by mistake, for example after the work returned and came back.

Runs are never deleted, so the approved patch can be found by the run and digest that the gate stores. The evidence itself is copied into the gate.

### Approvers are API users with approver roles

An entry in `users.yaml` can have `approves: [code-owner, security]`. Approver roles are free names, defined by the workflow definitions that use them, and independent of requester and operator. `scripts/identities.sh add-user <name> <role> [<approver role>...]` writes them.

`asf-governance-core` has the outbound port `Approvers` (roles of a user name), which the control plane implements with `ApiUsers`. The handler asks it, so no controller has to be trusted to pass the right roles. `SecurityConfiguration` opens the endpoints to both kinds of user, and the domain decides.

At startup the control plane logs a warning for each role of a gate in the current workflow that no user has. It does not refuse to start: a new installation has no users, and work below the tier is not affected.

`WorkItemView` gets the requester. Work items from before authentication have unverified names, but they follow `simple@1.0.0` and reach no gate.

Alternatives:

- **A third role, `approver`.** It could not tell a code owner from security, and an approver could not submit intents.
- **Let operators approve everything.** The operator runs the factory; that is no reason to judge its changes.

### API

| Call | Answer |
| --- | --- |
| `GET /gates` | Open gates that the caller can decide now |
| `GET /gates/{id}` | One gate with evidence and decisions |
| `GET /work-items/{id}/gates` | All gates of a work item, newest first |
| `GET /work-items/{id}/risk` | Latest tier with its reasons; 404 before the first assessment |
| `POST /gates/{id}/approve` | Body: `role`, `change` |
| `POST /gates/{id}/request-changes` | Body: `role`, `change`, `comment` |

A decision answers 400 for a missing field, 403 for the requester or a missing approver role, 404 for an unknown gate, and 409 for a closed gate, another change, a role that is no longer missing, or a person who has already approved. The problem detail names the case. `role` is always required, so that somebody with two roles says which one they decide for.

### Every decision is recorded as a signed one

The draft of the spec had signed and unsigned approvals. With personal tokens, both would store the same, so there is one kind, and it always has identity, time and digest. `sign-off-releases` can add asking for credentials again if regulated work needs it.

### The evidence

When a gate opens, governance copies the assessment and the latest report of each stage from agent execution, through a new interface `StageResults` in its `api` (changes, reports and highest claim of a work item). A report of a stage that succeeded is `PASSED`. `ATTENTION` marks tier 3, a tier raised by an agent, each deleted file and each binary file. Reports are the words of agents, and the API names the agent role with each.

## Risks / Trade-offs

- [Every code change waits for a person, and approvals become a habit] → The owner chose the safe default. `config/risk.yaml` can lower paths without a release, and the reasons show which rule asks.
- [Nobody can approve, because the only approver is the requester or a role has no user] → The warning at startup and `missingRoles` show it. After adding a user, the gate can be decided; cancelling always works.
- [One person with two API users approves their own work] → Operators create the users; the factory cannot know. The README says so.
- [A stage after a gate changes what was approved] → Nothing asks again, unless that stage has a gate too. The shipped gate is after the last stage, and the README tells authors of definitions to keep it so.
- [Path rules miss dangerous code, such as authorisation in an ordinary class] → It is still tier 2, and agents can raise it.
- [A rule set that names everything tier 0] → Changing the factory's configuration is up to its operators; agents cannot reach it.
- [The patch can be downloaded and applied before approval] → Until `deliver-pull-requests`, `DONE` is what says that a change is approved.
- [A comment from a reviewer enters the prompt] → Reviewers are authenticated people, like those who answer.

## Migration Plan

1. Let the old control plane finish its open workflows, as for every change of `dbos.application.version`, which becomes `"4"`.
2. Deploy `config/risk.yaml` and `config/workflows`, add approvers to the users file, and replace the control plane. To stay without gates, do not deploy `simple-1.1.0.yaml`.
3. Replace the agent workers and `config/agents`. Older workers work with the new control plane and claim no risk; an older control plane would lose the claims of newer workers.

Work items from before finish with `simple@1.0.0`, without gates. New columns have defaults, so the old release can still write its tables.

Going back works only while every unfinished work item follows `simple@1.0.0`, because the old release would pass every gate and does not know the new status. Then finish the open workflows, remove `simple-1.1.0.yaml` and the `approves` entries, which the old release refuses, and replace workers and control plane.
