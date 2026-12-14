# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- An agent answers `done` or `blocked`. A blocked run is a `FAILED` run, and `RunRepository` takes reports and changes only from runs that succeeded. Findings and tests of a Tester that found a defect are therefore lost today, apart from the summary in `blockedReason`.
- A patch is cumulative: it holds everything the work item changed so far. The next run starts from the latest one, and gets the reports of all earlier runs.
- `WorkflowInterpreter` is pure and has no state. Events are delivered at least once and unordered, and steps can repeat, so it cannot count rounds by what it sees.
- A work item knows the run it waits for and ignores the outcome of any other. Every transition is decided under its row lock.
- The interpreter already moves on by stage order, so a Coder that succeeds in a rework round leads to the Tester without further work.

## Goals / Non-Goals

**Goals:**

- A round is counted exactly once, whatever is repeated or arrives late.
- The interpreter stays the only place that decides what comes next.

**Non-Goals:**

- Structured findings with severity or location. Findings are Markdown, like every report; `add-review-agents` introduces structure.
- Separate limits for several verifying stages. Only one exists, so a work item has one count.

## Decisions

### Defects are a third outcome, not a kind of failure

The output schema allows `defects` beside `done` and `blocked`. `summary` says what was found in one or two sentences, and `output` holds the findings. A blank `output` makes the answer unusable, so the existing repair of unusable answers asks again.

The outcome has its own type at every level: `RunResult.DefectsFound(summary, findings)` in the contract, `RunOutcome.DefectsFound` and `RunStatus.DEFECTS_FOUND` in the domain, the path `/runs/{id}/attempts/{attempt}/defects-found` between worker and control plane, and the event `DefectsFound(runId, workItemId, stage, findings)`. Summary and findings use the existing columns `result` and `output`.

All roles share one schema. `Agent` describes `defects` as the answer for a checked work that is wrong, and the prompt of the Tester says when to use it. If the Coder uses it anyway, the interpreter blocks the work item.

Alternatives:

- **A flag on `RunResult.Failed`.** Every reader of a failed run would have to remember to check it, and the compiler would not help.
- **A verdict inside `Succeeded`.** `RunCompleted` would no longer mean that the next stage may start.

### A run that found defects keeps its report and changes

`FinishRunCommandHandler` collects the changes as for a success, with the same errors: a lost sandbox leaves the run open, and a rejected patch fails it. `outputs` and `changes` of `RunRepository` include runs with `DEFECTS_FOUND`.

So the Coder finds the failing test in its sandbox and can run it, and the Tester does not write it again. The Coder must not delete or weaken it; its prompt tells it to argue in its report instead, and the Tester decides.

Every run gets all earlier reports, oldest first, as today. This lets both agents see a defect that comes back. `StageOutput` and `StageReport` get a boolean `defectsFound`, which `Agent` shows in the tag of the report, so that the Coder knows which report to act on.

Alternatives:

- **Put the findings into the instructions**, as the clarifications are. The instructions are the task of a person; findings are a report of an agent and already have a way to travel.
- **Pass only the latest report of each stage.** Shorter, but the agents could go back and forth between two wrong solutions without noticing. The limit keeps the number of reports small.

### The workflow definition says where defects lead

`Stage` gets an optional `Rework(stage, maxRounds)`. `CompiledWorkflow` rejects a target that is not an earlier stage, and a `maxRounds` below 1. The built-in workflow becomes `implement`, then `test` with `Rework("implement", 3)`. Three is the number in the overview's example.

`Trigger.DefectsFound(stage, findings, roundsUsed)` leads to one of:

| Definition and count | Action |
| --- | --- |
| Rounds are left | `Action.Rework(target stage)` |
| `roundsUsed` has reached `maxRounds` | `Action.Block` with "Stage 'test' still found defects after 3 rework rounds:" and the findings |
| The stage has no `Rework` | `Action.Block` with "Stage 'implement' found defects:" and the findings |

Alternative: **always return to the previous stage.** It fits two stages only, and leaves no place for the limit.

### The work item counts the rounds

`WorkItem` gets `reworkRounds`. `WorkItemApi.rework(id, stage, runId, after)` does what `enterStage` does and adds one, but only when it accepts the new run. A repeated call finds that the item already waits for `runId`, gives the same answer and counts nothing. A late report names a run the item no longer waits for and is ignored. While the item is paused, the target becomes the `dueStage` and the round counts at once; resuming does not count it again.

The new workflow `defectsFound` first reads the count from `WorkItemView` in a step, then asks the interpreter, then performs `rework` and requests the run, with the check for a cancel that exists. Because the count is the recorded result of a step, a workflow that is repeated after it called `rework` still decides with the old count. Between reading and `rework` only a person's action can change the count, and that also changes the awaited run.

Alternatives:

- **Count the runs with `DEFECTS_FOUND`.** It needs no column, but then a person's answer could not allow new rounds without another marker.
- **Let the work item decide between rework and block.** The limit would leave the workflow definition, and the decision would be in two places.

### A person's action allows the full number of rounds again

`retry`, and with it `answer`, sets `reworkRounds` to 0, whatever blocked the item. Both run the blocked stage again, which is the Tester when the rounds are used up. This fits both things a person can want to say: that a finding is wrong, so the Tester can accept the change; or how to solve it, so the Tester confirms the defect and the Coder gets the findings and the answer.

Without the reset, the Tester would find the same defects and block again at once, and the answer would never reach the Coder.

Alternative: **let an answer run the Coder directly.** It saves one run of the Tester, but contradicts `work-item-recovery` and is wrong when the finding is.

## Risks / Trade-offs

- [The loop multiplies cost: up to 8 runs of up to 100 model calls each before a person is asked, and nothing limits tokens yet] → The limit is in the definition and can be lowered to 1; `add-run-budgets` adds limits on cost.
- [A wrong test of the Tester sends the Coder after a defect that does not exist] → The Coder argues in its report, the Tester is told to check each earlier finding again, and after the last round a person decides.
- [The Coder weakens the failing test] → The prompt forbids it and the Tester sees the changes. Reliable detection is `add-review-agents`.
- [Findings are text of an agent that read the repository, and reach the Coder] → Reports already travel this way, marked as reports and not as the task.
- [A model reports `blocked` for a defect out of habit] → The work item is blocked as today, so nothing gets worse. The prompt of the Tester is changed to name both cases.
- [`blockedReason` and, after an answer, the instructions hold the full findings] → Accepted: a person needs them to answer, and writes every answer.

## Migration Plan

- `work_management` gets `V6`, which adds `rework_rounds` with default 0. `agent_execution` needs no migration, as its status is text.
- The steps of existing workflows do not change; `defectsFound` is a new workflow. `dbos.application.version` stays `"2"`, and nothing has to run empty before the upgrade.
- Upgrade the control plane before the workers: an old control plane answers 404 to `defects-found`, and the run would be repeated. Old workers and the new control plane work together.
- The prompts in `config/agents` change with the workers. An old worker would reject the new outcome as unusable.
- Going back is possible only while no run is `DEFECTS_FOUND` and no event `DefectsFound` is pending: the old version cannot load such a run, and would mark the event as delivered without acting on it.
