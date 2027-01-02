# asf-work-management-core

Domain model and use cases of work items.

## Contents

- Package `domain.model`: `Intent`, `WorkItem`, `WorkItemStatus`, `Clarification` (entities and value objects)
- `WorkItem`: aggregate root that owns the lifecycle
- `TaskPlan`: aggregate root of the tasks of a work item, with a `PlannedTask` (what the plan says) and a `TaskProgress` (`TaskState`, runs, merge, conflict, reason) for each; `TaskOutcome`; `PlanCreatedEvent`, `TasksFinishedEvent`, `TasksBlockedEvent`; port `TaskPlanRepository`; `EnterTasksCommand`, `RecordTaskOutcomeCommand` (both answer with `TaskRequests`, through `TaskPlans`), `FindTasksQuery` (`TaskDetails`), `FindTaskPassQuery`
- `Intent`: entity, what a requester asked for; never changes
- `WorkItemActionTakenEvent`, `WorkItemAction`: recorded by the methods that a person calls (`answer`, `retry`, `cancel`, `pause`, `resume`, each with the name of the caller) after the check that the action is allowed, and not for a repeated `cancel`; the system's own end (`closed`) records none
- `IntentReceivedEvent`, `StageRequestedEvent`, `DeliveryRequestedEvent`, `WorkItemCancelledEvent`: recorded by `WorkItem`; in package `domain.event`
- `AwaitReviewCommand`, `ReviseWorkCommand`, `BlockInReviewCommand`, `MergeWorkItemCommand`, `CloseWorkItemCommand`: the orchestrator's way in for work in review (`inReview`, `revise`, `blockInReview`, `merged`, `closed`)
- `SubmitIntentCommand`, `EnterStageCommand`, `ReworkCommand`, `AwaitApprovalCommand`, `AwaitDeliveryCommand`, `RequestChangesCommand`, `CompleteWorkItemCommand`, `BlockWorkItemCommand` (the orchestrator), `RetryWorkItemCommand`, `AnswerWorkItemCommand`, `CancelWorkItemCommand`, `PauseWorkItemCommand`, `ResumeWorkItemCommand` (a person), `FindWorkItemQuery`, `FindRepositoriesQuery`: the way in, each with its handler; each pair in its own `application.<use case>` package
- `WorkItemDetails`, `WorkItemStatus`: what a query answers
- `FindWorkItemProgressQuery` with `WorkItemProgress` (`WorkItemKind`, `StagePosition`): a work item with its position in its workflow version and the allowed actions, for people; the orchestrator asks with `FindWorkItemQuery`, which reads no workflow
- `FindWorkItemsQuery` with `WorkItemPage` (`WorkItemSummary`, `PageStart`): the list, read through the port `WorkItemList`, with tier and cost from one lookup each per page
- `FindSimilarWorkQuery`: the open changes of a repository that ask for the same as a text (`OpenWork`, read through the port `OpenWorkList`), or the `IntentRejection` that an intent would get. It stores nothing
- `IntentSimilarity` (pure): compares words, not meaning. A word of the first line weighs 2, any other 1; the score is the weight of the shared words in that of the lighter text. A match needs a minimum score and three shared words, or the same text. At most three, best first
- `IntentRejection`: why an intent was refused
- `WorkItemActions`: carries out an action of a person and turns `ActionNotAllowedException` into a `WorkItemRejection`
- `WorkItemRepository`: outbound port, in package `domain.port`
- `RequestTestsCommand` (a person asks for tests) with `TestsRejection`: refuses a path outside the repository, an unconfigured repository, a missing workflow for tests and coverage that cannot be measured (`CoverageSupport`); the accepted request is an intent like any other
- `RequestReviewCommand` (a person asks for a review) with `ReviewRejection`; `WorkItem.createReview` and `ReviewRequestedEvent`
Requirements, in the same packages:

- `Requirement` (aggregate root: versions of `RequirementContent`, a `Split` into `Slice`s, `WorkInForce`: the version whose slices start, with the iteration and workflow version if there is one), `RequirementLink` (what a work item implements), `CriterionCoverage`
- `Backlog` (all requirements of a project with their work, pure), `RequirementWorks` (the work of one: status, open criteria, what is due), `RequirementRules`, `RequirementReader`
- `RequirementWorkStarter.startDue`: creates the work items that are due, each with an ID from its name. One with an obstacle, such as an owner who has left, waits and holds up no other
- `PlannedProjects`: what planning needs of `Projects` and `Workflows`; `PlanningRefusal`: every reason for a refusal, with its `subject`
- `PlanningTransactions.inProject`: outbound port, the lock and the transaction of everything that plans

Campaigns:

- `Campaign` (aggregate root: `Brief`, `SearchCriterion`, `CampaignLimits`, `CampaignMember`s with their `RepositorySearchState`; `PREPARING`, `RUNNING`, `STOPPED`, `DONE`, `ENDED`; a `revision` that every action of a person names), `CampaignLink` (what a work item belongs to), port `CampaignBriefs`
- `CampaignProgress` (pure): pilot, failure rate, what may start, whether to stop or end. `CampaignStates` reads the state of each target from its work item and pull request; `CampaignReader` puts together what people read; `BriefRule` alone decides `fromBrief`
- Use cases: create, change, choose targets, search again, start, stop, resume, end, leave out, find one and all, advance, claim and store a search, and `FindWorkItemBriefQuery`

Iterations:

- `Iteration` (aggregate root: `Capacity`, `Commitment`s, what people removed, `Submission` with `ScopeDecision`s), `ScopeChange`, `Proposal`
- `Scope`: commitments with their open work, their use of the capacity and the digest that approvals name
- `IterationPlans` (what keeps a plan from starting), `IterationReader` (what people read, with `IterationAction`s), `IterationReports` and `IterationEnds` (the report, and what closing does)
- `ImpactAnalysis` (pure) and `ScopeChanges`: what a change does, and applying it
- `ScopeSelection` (pure): from the judgments of the agent to a scope and the reason of each `Deferral`; `Proposals`, `ProposalText`

Reporting:

- `DeliveryFigures` (pure): what each `DeliveryFigure` counts in a `Period`, its value, the comparison with the period before and the list behind it; `EndedChanges` collects the `EndedChange`s from the other contexts; `FindDeliveryFiguresQuery`, `FindFigureWorkQuery`. `FindWorkOutcomesQuery` (`WorkResult`): how given work items ended, reviews and open ones included, whoever may see them; `DeliveryFigures.judgement` says what was accepted
- `StageCounts` (pure): open work by place, in the order of the stages; `ActiveIterations`; `FindOverviewQuery` (`Overview`)
- `WorkFigures`: outbound port that reads many work items at once; `VisibleProjects`: the projects that a list or figure covers

## Rules

- What the factory merged counts as accepted only by its review (`DeliveryFigures`, `MergeSamples` of governance, one lookup); the overview lists the reviews that the caller can give and shows a stop to those who see every project.
- A campaign never keeps the state of work: it is read from the work item each time.
- The ID of a work item of a campaign follows from campaign and repository, so that a repeated start finds it.
- The limit of a project counts the open work of all campaigns, ended ones too; work counts from its start until it ends, except while blocked without an open pull request.
- A failed target (blocked or cancelled) stops a campaign only once the pilot is over. Resuming excuses the failures of that moment; they stay in the denominator.
- A figure and the list behind it come from the same filter in `DeliveryFigures`. Never decide elsewhere what counts.
- Production: `RecordDeploymentCommand` keeps the first deployment of each work item, with its release if one holds it (port `ProductionRepository`); from it follow `RequirementStatus.DEPLOYED`, which counts as delivered wherever that is asked (`delivered()`), and the time to production, which is measured as the lead time, ending at that deployment.
- What is not known is left out and counted (`unknown`), or a lower bound (`complete`); without data a value is null. Never report zero for any of them, nor a verdict.
- `StageCounts` groups exactly as the list of work items filters. A new status needs a place in both, and in the filters of the dashboard in the portal.
- Figures ask each context once, however many work items there are.
- `WorkItemDone`, `WorkItemCancelled`, `WorkItemBlocked` and `ReworkRoundStarted` are recorded only on a change of state, for the metrics. A block names where it happened (`BlockCause`) and the agent roles whose rework rounds were used up, not its reason. `WorkItemCounts` is the port of `CountWorkItemsQuery`.
- Does not depend on `asf-work-management-api`; adapters translate.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).
- Similar work never stops an intent: `SubmitIntentCommand` does not look for it.
- The limits of `IntentSimilarity` come from the pairs in `src/test/resources/similar-intents.txt`. Add a pair before you change them.
- `WorkItemKind.ofStages` alone decides which work is a request for tests.
- An intent is accepted only if `SandboxApi` names its repository; if that cannot be asked, it is refused.
- `Projects` says which project a repository belongs to, which workflow version an intent to it follows, and what the caller may see. A repository of a project that they have no access to is answered like an unknown one, for reviews and requests for tests too. The list filters in the database, so that its pages stay full.
- A work item keeps the project and the workflow version that it got when its intent was accepted.
- State changes go through `WorkItem` methods. A `DONE` or `CANCELLED` item cannot change.
- `runId` is the run the item waits for. An outcome of another run is ignored without an error, or DBOS would repeat the step. Every action that requests a stage gives it a new one. Items from before it was stored have none and accept any.
- `TaskPlan` decides what runs and what is merged next, chooses the IDs of runs and merges and keeps them. A running and a merging task take a place of the limit. One merge at a time; while an agent resolves a conflict nothing else is merged, so its result cannot conflict again.
- A plan is changed together with its work item in one transaction that locks the work item first (`TaskPlanRepository.update`). Before a task starts, the plan asks `WorkItem.mayStartTasks`; a paused work item remembers the stage as due, and `resume` requests it.
- A pass ends once: with `TasksFinished`, or with `TasksBlocked` when nothing runs, merges or can start. A new pass runs blocked tasks again only if the last one ended for them, not after a pause. A task with changes to merge goes back to its merge and does not run again.
- `rework` counts a round only when the work item takes on the new run, so a repeated or late call counts nothing. A retry, an answer and requested changes set the count to 0.
- `AWAITING_APPROVAL` can be paused and cancelled, not answered or retried. `awaitingApproval` is kept during a pause, so that `resume` returns to waiting.
- `DELIVERING` (`delivering` is the flag) waits for change delivery, like a run: `awaitDelivery` is accepted only for the run that is awaited. It can be cancelled and, once delivery failed, retried (which delivers again); it cannot be paused or answered. `complete` ends it, `block` blocks it.
- A requested change is a `Clarification` of kind `REQUESTED_CHANGE`, so every later run receives it in order with the answers. Feedback of the pull request has the kinds `REVIEW`, `CHECKS` and `CONFLICT`.
- `IN_REVIEW` (`inReview` is the flag) waits for people, like `DELIVERING` waits for delivery, and keeps the delivered run as the one it awaits: feedback names it. `revise` applies only in review, also when paused from there (the flag stays), takes on the new run once, and counts a round only for failed checks without a review; a review allows all rounds again. Used-up rounds block at the first stage (`blockInReview`), so that a retry runs the Coder with the failed checks. `merged` finishes the work item in every status but `CANCELLED`; `closed` cancels it and keeps the reason as `blockedReason`. A paused work item that was in review is `IN_REVIEW` again when resumed without feedback. A person can pause and cancel work in review, not answer or retry it.
- `WorkItem.allowedActions()` is the one rule of what a person can do now; the methods of the actions are guarded by it.
- A person's action that the status does not allow throws `ActionNotAllowedException`, so the update rolls back. It must not extend `IllegalStateException` or `IllegalArgumentException`, which Spring translates on the way out of the repository.
- `createNew` records events, `createExisting` (loading from storage) does not.
- The repository contract is transactional: `create` stores intent, work item and recorded events together; `update` locks the row.
- A review is checked with `ChangeDeliveryApi` and uses the current workflow for reviews. The work item and the review are stored in one transaction (`WorkItemRepository.create` with `alongside`).
- Whatever changes requirements or iterations runs in `PlanningTransactions.inProject`. The numbers of both come from the locked row.
- The status of a requirement and what is due are computed from its work items. Store neither.
- A criterion is covered when every work item that serves it, and was not cancelled, is done and has a test for it. A new version opens only the criteria whose text it changes.
- A choice of a person is never undone by a proposal: not what they committed, removed or split.
- A decision names a digest. Whatever changes the scope or the effect of a change must change its digest.
- What people and agents wrote goes into the task of an agent between fences (`IntentText.fenced`).
- A work item blocked before its first stage (only a review, when the import failed) records `ReviewRequested` again on a retry, and refuses an answer.
- A submitted scope, or change of one, needs signatures if the iteration rules of its workflow version say so; `Submission` stores it and refuses an unsigned approval.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-execution-api`, `asf-project-workflow-api`, `asf-change-delivery-api`, `asf-quality-api`, `asf-agent-execution-api` (`RunCosts`), `asf-governance-api` (`RiskTiers`, `GateRecords`, `WorkHistory`), `commons-core`
- Used by: `asf-work-management-adapter-api`, `asf-work-management-persistence`, `asf-work-management-rest-api`

## Tests

`./mvnw test -pl asf-work-management/asf-work-management-core -am` (`WorkItemTest`, `TaskPlanTest`, `FindWorkItemProgressQueryHandlerTest`, `SubmitIntentCommandHandlerTest`, `DeliveryFiguresTest`, `StageCountsTest`, `FindDeliveryFiguresQueryHandlerTest`, `FindOverviewQueryHandlerTest`). The use cases are covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).

## Work from issues

`submitissueintent` starts the work of a label (the IDs follow from it, `IssueWorkIds`), `findissuework` finds it, and `answerasrequester` answers one question as a user who may submit to the project. `IssueText` removes what an issue does not show its readers, and `IntentText.ofIssue` fences the rest. `WorkItem.openQuestion` is the same for the same block and changes with every answer.
- `requestincidentanalysis`: the work item of an incident, of the kind `INCIDENT`, which overview and figures leave out.
- `awaitaction`: the work item of an incident waits for a decision about an action, also from blocked.
