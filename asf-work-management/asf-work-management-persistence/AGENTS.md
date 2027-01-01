# asf-work-management-persistence

JPA implementation of `WorkItemRepository`.

## Contents

- Packages `workitem` and `intent`: each holds the classes of that entity
- `WorkItemRepositoryJpa`: implements the port; translates recorded events to the records in `api` and appends them to the outbox
- `WorkItemJPA`, `IntentJPA`: rows, with one mapper per direction that is needed; `ClarificationJPA` is an ordered element collection of the work item, loaded eagerly; `in_review` is a flag column (V10)
- Package `taskplan`: `TaskPlanRepositoryJdbc` (plain JDBC) on the tables `task_plan` and `plan_task` (V14); the lock on the row of the work item protects the plan too
- `WorkItemRepositoryHelper`, `IntentRepositoryHelper`: Spring Data, used only here
- `WorkItemListJdbc`: the list of work items in plain SQL, ordered by the arrival of the intent and the ID; `V12` has its indexes
- `OpenWorkListJdbc`: the open changes of a repository with the text to compare: for work from a requirement, the title and text of its slice if the version is split, and otherwise the title and description of the version
- `WorkFiguresJdbc`: what the overview and the figures read of many work items, in plain SQL
- `V11` adds the pull request that a work item reviews
- `V13` adds the project, `default` for rows from before; the default stays, so that the previous release can insert
- Packages `planning` (`PlanningTransactionsJdbc`: the lock on `project_planning`), `requirement` and `iteration`: plain JDBC. `V15` adds the tables of requirements and what a work item implements, `V16` the urgent reason, `V17` iterations, with at most one planned and one running per project, `V18` the reports, `V19` changes of a scope, `V20` proposals

- Package `campaign`: `CampaignRepositoryJdbc` (plain JDBC, `V25`), one advisory lock for all campaigns; `V24` adds the campaign of a work item

## Rules

- Owns the `work_management` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- Do not read tables of other schemas. Events go to the outbox in the same transaction.
- Whatever reads one object from several tables with plain JDBC does so with `Isolation.REPEATABLE_READ`: readers take no lock, and would otherwise see half of what others store meanwhile.
- An event the translation does not know fails the write: add a case when an aggregate records a new one.

## Dependencies

- Uses: `asf-work-management-api`, `asf-work-management-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).

`intent` also holds the issue that asked for the work (`V26`); `issue_text` is what the issue said, which similar work is compared with.
