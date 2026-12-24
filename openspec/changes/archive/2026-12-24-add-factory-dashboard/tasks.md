# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people call. A new endpoint needs a rule in `SecurityConfiguration`, a row in `FirstSliceTest` and a reason in `SeparationTest`. Each group leaves `scripts/verify.sh all` green and can be merged alone.

## 1. Facts of the other contexts

- [x] 1.1 Add `WorkHistory` to governance with `ended` and `lastBlocked`, its queries and the index on `(type, recorded_at)`. Verify on PostgreSQL both ends of the period, a work item that was blocked twice, one without an entry, and an empty list of IDs; and in a test that the types it reads are those that `AuditEvents` writes.
- [x] 1.2 Add to `GateRecords` which of many work items had a request for changes at a gate about the change, in one lookup. Verify a gate about a specification, an approval, and a request that a later approval followed.
- [x] 1.3 Record `people_committed` with a merge, and read the parents of commits. Verify in `CheckPullRequestTest` a head of the factory with and without known authors, a commit of a person, a merge of the base branch alone, and a platform that fails after the merge was recorded; and in `PullRequestIT` with `FakeGitHub` a commit that is pushed and merged between two checks.
- [x] 1.4 Add to `ChangeDeliveryApi` how the pull requests of many work items ended: merged, closed or none, whether a review returned them, whether people committed, and the link. Verify in one lookup each status, an empty change, and rows from before 1.3.

## 2. Figures

- [x] 2.1 Add `DeliveryFigures`, pure. Verify in unit tests each row of the table in decision 4, each reason and the unknown case, an odd and an even number, no data, only one period with data, equal values, and a model without a price in either period.
- [x] 2.2 Add `FindDeliveryFiguresQuery` and its handler, with the list behind each figure from the same calculation. Verify in handler tests a member of one project, an unknown and a foreign project, a review of a pull request, and that each context is asked once for 100 work items.
- [x] 2.3 Add `GET /delivery-figures` and `GET /delivery-figures/work-items`, with the README. Verify in `FirstSliceTest` each role and each refused parameter, and that a merge after `until` changes neither answer.
- [x] 2.4 Measure with 5,000 ended work items with five runs and 20 model calls each, of which 2,000 are in the 180 days. Verify that 90 days answer within one second on a developer machine, and note the result here. If not, add indexes before anything else. *Measured on Dec 24, 2026, with 15 journal entries for each work item: 0.35 s at the first request and 0.22 s afterwards, so no index was added; the overview took 4 ms.*

## 3. Overview

- [x] 3.1 Let `GET /work-items` take several projects and `started=false`. Verify in `FirstSliceTest` that one project works as before, a mix with a foreign project, and paging.
- [x] 3.2 Add `StageCounts`, pure, with the order of the stages. Verify in unit tests each status, work blocked in delivery and paused in review, two workflows that share some stages, a version whose file is gone, and that the sum is the number of open work items.
- [x] 3.3 Add the blocked work that the caller can act on, and the active iterations. Verify an auditor, more than 20 blocked work items, one from before the journal, an iteration in review, and a requirement with an uncovered criterion that the report does not count either.
- [x] 3.4 Add `FindOverviewQuery` and `GET /overview`. Verify in `FirstSliceTest` that each count equals the length of the list that its filter gives, for a member and an operator, and that a foreign project changes nothing.

## 4. Dashboard

- [x] 4.1 Add the page with stages, *Needs you*, open work items and iterations, as `/` and first in the navigation. Verify in the tests of the pages the scenarios of *The dashboard is the first page*, an auditor, a decision by somebody else while the page is open, and the examples with `PortalExamplesTest`; with axe, the keyboard and at 360 pixels.
- [x] 4.2 Add the figures with period and projects in the address, and what each measures. Verify better, worse, equal and no verdict in words, a lower bound, unknown acceptance, a shared address with a foreign project, and that nothing asks for them every few seconds.
- [x] 4.3 Add `/figures` with the list behind a figure. Verify each figure, each reason, and a title that contains HTML.
- [x] 4.4 Extend `PortalIT`: a person signs in, sees a gate under *Needs you*, decides it, and after the merge finds the work item behind the lead time. Verify that existing steps that expect the list at `/` are adapted and pass.

## 5. Final check

- [x] 5.1 Extend `UpgradeIT`: work that the previous release finished is in the figures after the upgrade, with an unknown acceptance if its pull request was merged.
- [x] 5.2 Update the root `AGENTS.md`, *First slice* in `docs/requirements/project-structure-and-modules.md`, and screen 01 in `docs/requirements/portal-screens.md`, with what waits for which change. Verify that `ReadmeChecksTest` passes and that the links lead somewhere.
- [x] 5.3 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [x] 5.4 **(owner)** Open the dashboard on the real factory and compare one period with GitHub: the merged pull requests, and which of them people changed. Verify that the definitions match what the owner means. *The owner confirmed the definitions on Dec 24, 2026. Compared the same day, for 7 days, with two real pull requests merged with this version: number, lead time, cost and acceptance match GitHub and the recorded model calls. One was merged untouched. In the other the owner resolved a conflict with the base branch in a merge commit and kept the change of the factory as it was, so it counts as accepted, rightly. Two things were not seen on GitHub: an ordinary commit of a person right before the merge, which only the automated tests cover (`CheckPullRequestTest`, `PullRequestIT`), and an edit of the change inside a merge commit, which the factory does not notice, as it counts every merge as one of the base branch.*

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
