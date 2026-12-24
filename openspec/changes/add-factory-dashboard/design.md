# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- A work item stores its status and no time. Only the arrival of its intent is known, so neither *merged when* nor *blocked since when* can be asked of work management.
- The audit journal (`governance.audit_entry`) has an entry for each `WorkItemDone`, `WorkItemCancelled` and `WorkItemBlocked`, written in the transaction of the event, with its time. Entries cannot be changed or deleted, and there is no retention.
- `asf-work-management-core` already asks the other contexts through their `api`: `RunCosts.ofWorkItems` and `RiskTiers.of` answer for many work items in one lookup, and `IterationReports` composes the report of an iteration.
- `GET /gates` and `GET /scope-approvals` already answer what the caller can decide, with the time since when it waits. The portal polls both on every page.
- `CheckPullRequestCommandHandler` records a merge before it looks at the commits. The authors of a change set are those up to the last feedback, so a commit that a person pushes right before the merge leaves no trace.
- `GET /work-items` filters by one project, one stage and several statuses.

## Goals / Non-Goals

**Goals:**

- A figure and the list behind it come from the same calculation, so they cannot differ.
- Figures cover the time before this change, as far as the journal reaches.
- An upgrade and a return to the previous release lose no data.

**Non-Goals:**

- Trends over time and charts. There are two periods, now and before.
- Figures per agent version or role: `add-agent-console`.
- Escaped defects, deployments, targets, campaigns and canaries, see the proposal.
- Export. `add-observability` serves monitoring tools.

## Decisions

### 1. Computed on request, without a read model

```
 GET /delivery-figures                GET /overview
          |                                 |
          v                                 v
   DeliveryFigures (pure)             StageCounts (pure)
          ^                                 ^
          |                                 |
  own rows: project, arrival, title, status, stage, workflow   work management
  when it ended, blocked last                                  WorkHistory       (governance, new)
  requests for changes at gates                                GateRecords       (governance, many at once)
  how pull requests ended                                      ChangeDeliveryApi (many at once)
  cost                                                         RunCosts          (exists)
```

Each request asks each context once, whatever the number of work items.

The proposal once planned read models fed by events. Events arrive at least once and in any order, a new table would start empty or need a backfill from other schemas, and a definition that changes would need a rebuild. All facts are stored already, and the work items that end in 90 days are few for PostgreSQL.

*Alternative:* the read model. It becomes worthwhile when the limit of task 2.4 is missed.

### 2. In work management, not in a context of its own

The work items, their projects and their iterations are here, this core already uses the `api` of the others, and the rules of access to lists are here. Two queries, `FindOverviewQuery` and `FindDeliveryFiguresQuery`, and pure classes for the arithmetic.

*Alternative:* `asf-reporting`. It would own nothing and need a new contract for every row it reads from here.

### 3. Times come from the journal

Governance gets the interface `WorkHistory` in its `api`:

- `ended(from, until)`: the work items that were done or cancelled in this time, with when and which. `from` is included, `until` is not.
- `lastBlocked(ids)`: when each was blocked the last time.

An index on `(type, recorded_at)` serves the first. A blocked work item without an entry is from before the journal: its time is that of its intent, and the answer marks it as not exact.

*Alternative:* columns `ended_at` and `status_since` on the work item. They need a backfill from the journal anyway, and the previous release would leave them empty after a return to it.

### 4. What counts

The candidates are the work items that ended in the period, in the chosen projects that the caller may see, without reviews of pull requests.

| Work item | Lead time | Acceptance | Cost per merged pull request |
| --- | --- | --- | --- |
| Done, pull request merged | yes | yes | yes |
| Done, no pull request | yes | no | no |
| Cancelled, people closed the pull request | no | yes, not accepted | next to it |
| Cancelled otherwise | no | no | next to it |

- Lead time is a median, as one work item that waited over a holiday would move an average by days. For an even number it is the mean of the two in the middle.
- Cost is an average, so that times the count it gives what was spent. It covers all runs of the work item, those of rework included.
- Closed pull requests count in the share. Without them, ten closed ones and a clean merge would be 100 %.
- *Accepted without changes* is `false` with reasons `CLOSED`, `GATE`, `REVIEW` and `COMMITS`, `true`, or unknown. One reason is enough for `false`, also if another is unknown. The owner confirmed two consequences on Dec 24, 2026: a request for changes after the merge does not count, and neither does rework of the factory that no person asked for.

The change to the period before is better or worse by the direction of the figure: less time, a higher share, less cost. Equal values are neither. If either side has no data, or either cost is a lower bound, there is no verdict, and the answer says why.

### 5. A period has a fixed end

`GET /delivery-figures?days=14&project=…&until=…` answers `until`, which is now if the caller names none. The list, `GET /delivery-figures/work-items` with the same parameters and `figure`, is opened with that `until`. So a merge in between does not change what is behind a figure. `days` is 7, 14, 30 or 90, and `until` is not in the future; anything else is a 400 that names the parameter.

The cost of a work item that ended can still rise by a call that is being reported. That is a matter of seconds, and accepted.

### 6. Stages are counted as the list filters them

The counts group by status and stage exactly as `GET /work-items` filters, so each count is a link:

| Row | Working | Waits for a person | Blocked | Paused |
| --- | --- | --- | --- | --- |
| Not started | `RECEIVED` | | `BLOCKED` without a stage | `PAUSED` without a stage |
| Each stage | `IN_PROGRESS` | `AWAITING_APPROVAL` | `BLOCKED` | `PAUSED` |
| Delivery | `DELIVERING` | | | |
| In review | | `IN_REVIEW` | | |

Work that is blocked or paused in delivery or in review keeps its last stage, and is counted there. The number of decisions that wait in the factory is the sum of `AWAITING_APPROVAL`.

The list learns two things: `project` can be repeated, and `started=false` finds what has no stage yet.

Stages of different workflows with one name are one row. Their order starts with the version that most open work follows. The others add their stages after the one that comes before them there. Only stages with open work are answered.

### 7. What the user can act on

The portal joins three answers and sorts them by their time: `GET /gates`, `GET /scope-approvals` and `blocked` of the overview. The first two exist and are loaded already; a fourth that repeats them could differ from the number in the navigation.

`blocked` holds the blocked work items that the caller may answer or retry, by `allowedActions` of the work item and `Projects.maySubmit`, so none for an auditor. It has the longest waiting 20 and the number of all, which links to the list.

### 8. Iterations

The overview answers each active iteration of the projects with its number, goal, end, and how many commitments it has and has finished, by `IterationReports.finished`. It reads neither costs nor findings, so it does not compute the report. An iteration in review is not active, and its page asks for decisions.

### 9. Commits before a merge

When the platform says that a pull request is merged, the check reads its commits: one that the factory did not push and that has one parent is a change by people. A commit with several parents is a merge of the base branch.

It reads them also if the factory made the head. The authors known so far would be a wrong answer then: they include somebody who only merged the base branch, and lack those whose commits the factory merged when it pushed the end of a round.

The merge is recorded first, as today. The answer is stored afterwards in a new nullable column `people_committed`, by the same check. If reading fails, it stays null, which means unknown. It is not tried again, as a merged pull request is no longer followed. Merges from before this change are null too, unless authors are known.

`ChangeSet.authors` stays as it is: it decides who may approve, and a merge ends that question.

*Alternative:* compare the merge commit with the approved change. After a squash or a moved base branch that is a comparison of patches, with a guess at the end.

### 10. API, access and pace

| Call | Who | Pace in the portal |
| --- | --- | --- |
| `GET /overview?project=…` | requesters, operators, auditors | as other lists |
| `GET /delivery-figures`, `GET /delivery-figures/work-items` | the same | on opening and on request |

Neither is below a path that `ProjectSeparation` covers: both filter by `Projects.accessOf`, and `SeparationTest` gets the reason. Without `project` they cover every project that the caller may see. One that the caller may not see adds nothing, as an unknown one.

Figures are not polled, as they rest on many rows and hardly change in seconds. The page says when they were calculated and has a button to do it again.

### 11. The page

`/` is the dashboard, with `days` and `project` in the address. The choice of projects holds for figures, stages, open work and iterations, and not for *Needs you*, where it would hide what waits. `/figures` lists what is behind a figure. Its order is that of the mockup: figures, stages, then the newest open work items beside *Needs you* and the active iterations. On narrow screens *Needs you* comes first. Bars of stages are drawn from the counts, and their numbers are text. Amber marks only *waits for a person* and *blocked*.

Each part loads by itself, so one that fails leaves the others.

## Risks / Trade-offs

- [Small numbers: with three merged pull requests, a change says little] → Each figure states its count.
- [A long lead time can be the fault of people who let a gate wait] → The page says that it includes waiting. Time at gates is a metric of `add-observability`.
- [A commit of a person that only resolves a conflict counts as a change if it has one parent, as after a rebase] → Accepted. The list names the reason, so people can judge.
- [Acceptance starts with unknown ones, from merges before this change] → They are left out, and their number is shown. After one period there are none.
- [The journal becomes a source of figures] → Only through `WorkHistory`, whose test holds it to the names of the entries in `AuditEvents`.
- [Computing on request gets slower with more work] → Task 2.4 sets the limit and measures it.

## Migration Plan

1. Deploy the control plane; the other processes need no change. One migration adds an index to the journal, another a nullable column to `change_set`.
2. Figures are there at once, for the time since the journal exists.

To go back: the previous release ignores both. What is merged meanwhile has an unknown acceptance later.
