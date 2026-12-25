# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- `RequestRunCommandHandler` pins `ReleasedVersions.latest(role)` when a work item first runs a role, in the transaction that stores the run. The command holds the repository.
- `RunResult.Failed` has a cause, `AGENT` or `FACTORY`, stored on the run since `evaluate-agents`. A run that failed in a work item blocks it; so does a failed task, once the other tasks end.
- `WorkItemBlocked` says where a work item got stuck (`stage`, `delivery`, `checks`) and not why. `stage` covers used-up rework rounds, questions of the Analyst, a check that could not run and a policy without a decision alike.
- Only the Coder has a suite. Any other role is released with a reason.
- `GET /agents` is open to requesters, and project separation relies on it naming no project.

## Goals / Non-Goals

**Goals:**

- The figures that end a canary can be recomputed from stored rows, and the record holds them.
- Doubt favours the canary: what cannot be blamed on the agent does not count.
- No workflow changes its steps, and `dbos.application.version` stays.

**Non-Goals:**

- Comparing a canary with the released version. `add-agent-console` does that; here only fixed limits count.
- Making a canary a condition for a release.
- Showing canaries in the portal. The dashboard row that `portal-screens.md` gives to this change moves to `add-agent-console`.
- Canaries of roles that work without a repository, such as the Iteration Planner, which pins no version.

## Decisions

### 1. A canary is an aggregate of agent execution

`AgentCanary`: role, version, repositories, limits, who started it, when and why, whether the version was evaluated, and how it ended.

```
            operator releases its version
          +------------------------------> RELEASED
          |
RUNNING --+-- operator withdraws it -----> WITHDRAWN
          |
          +-- a limit is exceeded -------> FELL_BACK   (limit and figures recorded)
```

An ended canary never runs again; a new one of the same version starts counting anew. A partial unique index on `role` where the status is `RUNNING` holds "one per role" also for two requests at once.

The limits are copied into the canary when it starts, so that a changed configuration does not move them under it.

### 2. The choice at the pin

`RequestRunCommandHandler` asks for a running canary of the role that names the repository of the task, and otherwise takes the released version. `agent_pin` gets a nullable column `canary`, so that a canary counts exactly the work items that it got, and not those that use the same version for another reason. Nothing else changes: a pin holds for good, which gives "work in progress keeps its version" and "finishes with the canary" for free.

A canary that ends between the choice and the pin gives one more work item its version. That is harmless, and not worth a lock.

### 3. Who may become a canary

The rule is that of a release: a version that was released before may; one of a role with a suite must have passed against the version in use; one of a role without a suite needs a reason. Both handlers ask one domain service, `ReleaseRule`, since use cases do not use each other.

The spec so far asked for a passed evaluation always, which would leave canaries to the Coder. Roles without a suite need them most, as nothing else tests their versions.

Also refused: the released version itself, no repository, and a repository that execution does not have (`SandboxApi.repositories()`, as evaluations do).

### 4. What counts

All figures come from pins, runs and model calls of agent execution, for the role of the canary only.

| Figure | Counted |
| --- | --- |
| Run | ended as succeeded, with defects, or failed with the cause `AGENT` and without a question. Failures of the `FACTORY`, questions and cancelled runs do not exist for a canary |
| Work item | has the pin of the canary and at least one such run |
| Failed run | such a run that failed |
| Blocked work item | has a failed run, or used up its rework rounds with the role taking part. It stays counted after a person got it going again |
| Average cost | model calls of the counted runs, divided by the counted work items |

A work item counts from its first ended run, not from its end. Blocked work shows within hours while good work waits days for a review, so counting ended work only would make every canary look bad at first. This way unfinished work dilutes the shares: a fall-back can come late, but not for that reason too early.

**Questions.** An agent asks people by answering `blocked`, which the worker reports as a failure with the cause `AGENT`, like a schema that it broke. The worker now marks such a failure (`RunResult.Failed.question`, stored in `run.question`), for every role, as nothing tells a Coder that asks from one that gives up. The cause stays `AGENT`, so evaluations still count it. A worker of an older release sends no mark, so its questions count as failures until it is replaced.

*Alternatives:* excusing the Analyst and the Planner only, which blames a Coder for a justified question; a third `FailureCause`, which an older control plane could not read and evaluations would have to learn.

**Used-up rounds.** This is the one fact that agent execution does not have. `Action.Block` of the interpreter names the agent roles of the stages from the one that the work returned to up to the one that sent it back, for defects, unmet exit criteria and failed checks of a pull request. It names none for questions, a failed stage, a check that could not run or a policy without a decision. The roles travel through `WorkItemApi.block` and `blockInReview` into a new nullable component `roundsUsedBy` of `WorkItemBlocked`. A subscription marks the pins of these roles (`agent_pin.rounds_used_at`). An event of an older release has none and marks nothing.

All roles of the loop are marked, as nothing tells a Coder that cannot fix a defect from a Tester that invents one. With one canary only its own role matters.

*Alternatives:* guessing the cause from the latest run when the event arrives: a person may have retried by then, and a succeeded run hides a failed check. Reading the reason: it is free text, partly by agents.

### 5. The limits

| Setting (`asf.canary.*`) | Default |
| --- | --- |
| `min-work-items` | 10 |
| `max-blocked` | 40% |
| `max-failed-runs` | 30% |
| `limitUsd` of the request | none: whoever starts a canary states it |

Below `min-work-items` nothing ends a canary. From then on a figure *above* its limit does. Chance that a canary is ended over 40% blocked, judged after each work item from the 10th to the 30th (simulated, work items independent):

| True share of blocked work | At the 10th | By the 30th |
| --- | --- | --- |
| 10% | 0.2% | 0.4% |
| 20% | 3% | 9% |
| 30% | 15% | 37% |
| 50% | 63% | 94% |
| 60% | 83% | 99.6% |

With 5 work items a version that blocks 20% would end 18% of the time; with 20, a bad one does twice the damage. A failed run blocks its work item, so `max-failed-runs` matters mainly for work with many runs, such as tasks of a plan.

The cost limit is an average in dollars per work item, for the runs of the role. Like `limitUsd` of an evaluation it has no default: a Coder and a Reviewer differ too much for one, and a multiple of the released version would need a baseline that a new repository does not have.

*Alternative:* limits relative to the released version. Better in a repository where much work is blocked anyway, but it needs enough recent work of the same repositories, and the baseline could itself be ten items of noise.

### 6. `CanarySweep` judges

Every `asf.canary.sweep-interval` (1m) the control plane pushes `JudgeCanariesCommand`. For each running canary it reads the figures and calls `AgentCanary.judge(figures, now)`, which ends it or does nothing. The update applies only while the row is `RUNNING`, so a sweep that races with a person or with a second sweep changes nothing.

A sweep, not a reaction to events: costs, runs and marks arrive in any order, and a missed or repeated event cannot matter. A minute more of the canary is cheap.

It logs a warning, and `AgentCanaryEnded` goes to the outbox in the same transaction.

### 7. Release and withdrawal

There is no separate "promote". Releasing the version of a running canary by `POST /agents/{role}/releases` ends the canary as `RELEASED` in the transaction of the release. If the canary fell back meanwhile, the release is refused as one that came second is, so that nobody releases what has just failed without seeing it. Asked again, it follows the usual rule.

Releasing *another* version while a canary runs is allowed, as going back must never wait. The canary goes on, and its own release then needs an evaluation against the new version in use, which the rule asks for already.

### 8. The API

| Request | Who | Answer |
| --- | --- | --- |
| `POST /agents/{role}/canaries {version, repositories, limitUsd, reason?}` | operator | 201 with the canary, 400, 409 with the reason, or 503 if the configured repositories cannot be read |
| `GET /agents/{role}/canaries` | operator, auditor | newest first: repositories, limits, figures so far or at the end, how it ended, by whom and why |
| `POST /agents/{role}/canaries/{id}/withdraw {reason}` | operator | 204, 400 without a reason, 404, or 409 if it has ended |
| `GET /agents` | as today | also the version in canary, without its repositories |

`AgentCanaryStarted` and `AgentCanaryEnded` get journal entries: role, version, outcome, limit and figures; no person if it fell back, and no reasons, as for releases. `SeparationTest` gets an entry for each new operation: they serve operators and auditors, who see every project.

## Risks / Trade-offs

- [A repository where much work is blocked whatever the agent does ends a good canary] → The record names the figures, the limits are settings, and the README advises repositories with steady work.
- [Low volume: 10 work items can take weeks] → The canary view shows how many count so far. A person can withdraw or release at any time.
- [An Analyst canary that asks a question every time, or a Coder that always answers `blocked`, never falls back] → Doubt favours the canary. The README says so; people judge.
- [A bad Tester canary hides behind the Coder, or the reverse] → One canary at a time per repository is advised, not enforced.
- [Bad changes that no agent notices count as success] → Not a clear failure. The acceptance figures and `add-agent-console` show them.
- [A fallen version can be released directly afterwards] → A person's decision; `GET /agents/{role}/canaries` shows the fall.

## Migration Plan

Replace the control plane, then the agent workers, before the first canary. `V22__agent_canary.sql` adds a table, two nullable columns to `agent_pin` and one to `run`; nothing changes until somebody starts a canary.

To go back, withdraw running canaries and deploy the old release, which ignores the table and columns. Work items that got a canary keep its version.
