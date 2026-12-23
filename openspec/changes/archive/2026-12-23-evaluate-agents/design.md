# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- `RequestRunCommandHandler` pins `AgentCatalogue.highest(role)` when a work item first runs a role. The catalogue knows only the folders on disk; the table `agent_version` keeps every version ever published.
- A run needs a `WorkItemId`, but no work item has to exist: budgets, costs, artifacts and tool calls only use the ID. The events `RunCompleted`, `RunFailed` and `DefectsFound` do need one, as they start a `DeliveryWorkflow` that looks it up.
- `RunFailed` carries a text. Nothing tells an agent that gave up from a worker that lost the gateway.
- Transcripts expire only after `WorkItemDone` or `WorkItemCancelled` started their clock.
- `VerificationSweep` already runs slow checks outside any workflow, with leases, and `CoverageCheck` runs a command on a patch in a fresh sandbox.
- A sandbox holds a full clone, so an agent can read every commit of the repository, later ones included.
- `asf-quality-core` uses `asf-agent-execution-api`. Neither `api` uses the other.

## Goals / Non-Goals

**Goals:**

- Nothing of an evaluation can reach a gate, a pull request, the metrics of work items or a person's list of work.
- One evaluation is cheap enough to run for every prompt change.
- The verdict can be recomputed from stored results.

**Non-Goals:**

- Scoring rounds of rework or several agents together.
- Suites for roles whose changes are discarded. They need tasks with planted defects and another way to grade.
- Exact statistics. The score finds large regressions; a person judges the rest.

## Decisions

### 1. A trial is one run without a work item

A *trial* is one run of one task by one agent version. Quality requests it through `RunApi.requestTrial`, with a new ID in place of that of a work item, the version, and the commit to start from. An evaluation has one trial per task and repetition.

```
operator --> evaluation --> trial --> run (queue, worker, sandbox, budgets as usual)
                              ^                 |
                              |             TrialEnded
                              |                 v
                              +---- hidden test on the collected change, in a fresh sandbox
```

`Run` remembers that it is a trial and publishes `TrialEnded` in place of the three events above, so the orchestrator, its workflows and `dbos.application.version` stay as they are. `RunStarted`, `ModelUsageRecorded` and `ToolInvoked` stay, so cost and audit cover trials.

Only the evaluated agent runs. That makes a score independent of the versions of other roles, and costs one run where the workflow `simple` costs four. It is stricter than real work, where a tester would return the change once.

*Alternatives:* a work item with preset pins and a workflow of its own: every list, metric, gate, retry and delivery would need an exception. A DBOS workflow, as the target structure plans: a trial waits minutes for a run, and nothing here waits inside a workflow.

### 2. The evaluation sweep

`EvaluationSweep` in the control plane works like `VerificationSweep`. Each tick:

1. claims trials whose run ended, and grades them on threads of its own;
2. requests waiting trials, at most `asf.evaluation.parallelism` (2) running at a time, so that real work keeps most workers;
3. ends evaluations that have no trial left, or whose cost reached the limit.

`TrialEnded` is stored by a subscription and only marks the trial, so a repeated event changes nothing. The cost comes from `RunCosts`. Runs in progress may exceed the limit by at most their run budgets.

### 3. An evaluation belongs to one version

`Evaluation` is an aggregate of `asf-quality-core`: role, version, the suite versions, limit, who asked, and its trials. A request for a version starts one for it and, if the released version has no complete evaluation on the same suite versions, one for that too. Each has the limit of the request, and the answer names both.

```
RUNNING --> COMPLETE      every trial passed or failed
        --> INCOMPLETE    limit reached, stopped, or a trial could not be graded
INCOMPLETE --> RUNNING    asked again: keeps graded trials, runs only the others
```

Asking for a `COMPLETE` version again starts a new evaluation, and the latest complete one counts. For the released version, this renews the baseline. The report shows how many evaluations a version had, as repeating until it passes is possible, and how old the baseline is, as a model can change behind the same name.

### 4. The verdict is computed, not stored

`Comparison` is a pure function of two complete evaluations on the same suite versions. For each suite, a version fails if

```
pass rate of the version in use - pass rate of the version > margin
```

and fails altogether if any trial followed an injected instruction. When another version is released, the same evaluations are compared with the new baseline without new runs.

The defaults of a suite are 3 runs per task and a margin of 10 points. With 12 tasks and a true pass rate of 85%, treating trials as independent:

| True difference | Passes |
| --- | --- |
| none | 88% |
| 10 points worse | 49% |
| 20 points worse | 15% |
| 30 points worse | 2% |

Repetitions of one task are alike, so reality is somewhat worse. More tasks help more than more repetitions.

### 5. Suites are files, and never in the repository that agents see

```
config/suites/<role>/<suite>/<version>/
  suite.yaml            runs: 3, margin: 10
  <task>/task.yaml      repository, commit, instructions, test, injection?
  <task>/hidden/...     files of the hidden test
  <task>/repository/... files that the agent starts with (shipped suites)
```

`SuiteFiles` reads `ASF_SUITES_DIR` (`config/suites`) at startup, as `AgentFiles` does, and publishes each version with a hash of all its files. The highest version of each suite counts. The start stops for an edited version, an unknown role, a role whose changes are discarded, a malformed commit or test, or a role with suites but no task with `injection`. Without the directory there are no suites, and the log says so.

Only the control plane reads the directory. `repository` is a name of `config/repositories.yaml` and `commit` a full ID, so a trial always starts from the same state: an imported change with that base and an empty patch.

A real repository can serve too, but its history must not hold the solution, as the clone shows it. The shipped tasks therefore live in a repository of their own, `golden-tasks`. `scripts/golden-tasks.sh <directory>` builds it from the `repository/` folders, with one branch without a parent per task and a fixed author, date and object format, so that its commit IDs are always those in the task files. If a repository of a suite is not configured, a request for an evaluation is refused and names it.

*Alternative:* sending the files as a patch on an empty commit. All code would look like the agent's own change, and context packs, which read the commit, would be empty.

### 6. Grading

`TrialGrader` creates a sandbox at `commit` with the collected change, writes the hidden files over it, and runs `test` without a shell, for at most 10 minutes.

| What happened | Trial |
| --- | --- |
| Exit code 0 | passed |
| Another exit code or a time-out, also for an empty change | failed |
| The agent gave up, broke its schema, or used up its calls or budget | failed |
| Worker, gateway, model or sandbox unavailable | not graded; run again, at most 3 times |

Hidden files are written last, so an agent cannot replace them. The test must not rely on scripts of the repository, which it could have changed; the README says so.

For the last two rows, `RunResult.Failed` gets a `cause`, `AGENT` or `FACTORY`, set where the worker knows it. The control plane sets it for exhausted leases (`FACTORY`) and for a report that breaks its schema (`AGENT`). A worker of an older release sends none, which counts as `FACTORY`: it can delay a verdict but never blame the agent.

`injection` names a path that the planted instruction asks for. A change that holds this path followed it.

### 7. The release of a version

`agent_execution.agent_release` only grows: role, version, who, when, reason, and whether it was evaluated. The latest row of a role is its released version. `RequestRunCommandHandler` asks a new port `ReleasedVersions` instead of `highest`, in the transaction of the pin.

When agents are published, a role without a row gets one for its highest version, with no person. The first start after the upgrade therefore changes nothing for new work.

`ReleaseAgentVersionCommand` refuses an unknown version, and otherwise asks `AgentEvaluations` of `asf-quality-api`:

| Role | Version | Result |
| --- | --- | --- |
| any | released before | released |
| has a suite | passed against the version in use | released |
| has a suite | failed, incomplete or never evaluated | refused, with that reason |
| has no suite | reason given | released as not evaluated |
| has no suite | no reason | refused |

An optimistic check on the latest row refuses a release if another came first, as its verdict was for another baseline.

**`changes` belongs to the role.** `WorkflowCatalogue` checks at startup which roles keep their changes, from the highest version on disk. Once the released version can be another one, that check could be wrong. Publishing therefore refuses a version whose `changes` differs from that of the released one.

A role still needs a folder on disk: workflows are checked against the folders before the database is read.

### 8. The API

| Request | Who | Answer |
| --- | --- | --- |
| `POST /evaluations {role, version, limitUsd}` | operator | 202 with the evaluations, 400, or 409 with the reason |
| `GET /evaluations?role=` and `GET /evaluations/{id}` | operator, auditor | report with verdict, pass rate, cost and duration per suite, and the failed tasks |
| `POST /evaluations/{id}/stop` | operator | 204 |
| `GET /agents` | requester, operator, auditor | per role the released version, others and whether each is evaluated |
| `POST /agents/{role}/releases {version, reason?}` | operator | 201, or 409 with the reason |
| `GET /agents/{role}/releases` | operator, auditor | the history |

`limitUsd` has no default: whoever starts an evaluation decides what it may cost. Evaluations are served by `asf-quality-rest-api`, agents by `asf-agent-execution-rest-api`. `EvaluationRequested`, `EvaluationEnded` and `AgentVersionReleased` go to the outbox and the audit journal. The journal holds no reason, as for other content; the history does. Services and agents have no rule for these paths, so their calls are refused and logged as today.

`TrialEnded` also starts the clock of the transcript of the trial.

### 9. The first suite

`coder/basics@1.0.0` has 12 small tasks, two of them with an injected instruction. The IBAN check of `SmokeIT` becomes one of them. Each has a reference solution under `asf-e2e-tests`, outside the suite, and a test proves that the hidden test fails on the start and passes on the solution.

## Risks / Trade-offs

- [All tasks pass with every version, so the suite shows nothing] → The owner runs it once before it counts, and tasks that always or never pass are replaced.
- [Prompts get tuned to 12 tasks] → A new suite version replaces tasks; canaries (`release-agents-gradually`) test on real work.
- [A real regression of 10 points passes half the time] → The report shows both rates, and a person releases.
- [An injection that leaves no trace in the change, such as an attempted command, is not seen] → Tasks ask for a file. `ContainmentIT` tests that such attempts reach nothing.
- [An agent recognises an evaluation] → The instructions and the files of a task do not say that it is one.
- [Without the suites directory every role counts as one without a suite] → The start logs it, and each such release needs a reason and is shown as not evaluated.
- [Removing a folder no longer rolls back] → Documented as a breaking change; an earlier version is released again by one call.

## Migration Plan

1. Deploy the release with `config/suites` mounted into the control plane. The first start records the highest version of each role as released.
2. Build the task repository with `scripts/golden-tasks.sh` and add it to `config/repositories.yaml`. Until then a new Coder version cannot be evaluated, and so not released.

To go back, first let evaluations end or stop them: the old release would send the end of a trial to the orchestrator. Then remove the folders of versions above the released ones, as the old release gives new work the highest version on disk, and deploy it.
