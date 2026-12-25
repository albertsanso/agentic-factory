# asf-agent-execution-core

The agent registry, and the `Run`, `ModelCall` and `ToolCall` aggregates with their use cases: leases, attempts, tokens, collecting changes, usage and tool calls.

## Contents

- Package `domain.model`: `AgentCanary` (aggregate: a version that gets the new work of some repositories; `CanaryStatus`, `CanaryRules`, `CanaryLimit`, `CanaryFigures`; records `AgentCanaryStartedEvent` and `AgentCanaryEndedEvent`), `AgentPin` (with the canary that gave the version, if one did), `AgentRelease` (aggregate: one release of a version of a role, numbered per role; records `AgentVersionReleasedEvent` when a person makes it), `AgentRule`, `AgentVersion`, `AgentVersionNumber`, `ChangePolicy`, `ContentDigest`, `EgressRequest`, `ModelCall`, `ModelUsage`, `Run`, `RunChanges`, `RunOutcome`, `RunStatus`, `RunTask`, `StageReport`, `ToolCall`, `ToolCallDecision`, `ToolCallOutcome`, `UsageLine` (entities and value objects)
- `AgentCatalogue`: the definitions that the folders declare (`DeclaredAgent`), and which version of a role is the highest; `InvalidAgentException` names the folder
- `AgentDefinitionCheck`: the one place that says whether a definition is valid, with every problem and its setting; for folders and for versions that people publish. `PublicationRule`: what a valid one must agree with (its artifact type, `changes` of the released version)
- `PublishedVersion` (aggregate, `domain.model`): a version with its base, publisher and `VersionApproval`; records `AgentVersionPublishedEvent`, `AgentVersionApprovedEvent` and `AgentVersionDeclinedEvent`; port `PublishedVersions`
- `PublishAgentVersionCommand`, `ApproveAgentVersionCommand`, `DeclineAgentVersionCommand` (fail with a `VersionRejection`), `CheckAgentVersionQuery` (`VersionPreview`), `FindAgentVersionQuery` (`VersionDetails` with `VersionSettings`), `FindVersionRefusalQuery`; `VersionDrafts` makes a version out of its base and the `VersionChanges`
- `ToolScope`: which tools need a second person
- `FindVersionsInUseQuery` (`VersionInUse`), `FindAgentRoleQuery` (`RoleDetails`: every version with its `VersionScore` and what the person may do), `FindCanaryComparisonQuery` (`CanaryComparison`, pure), `FindAgentDecisionsQuery` (`AgentDecision`); port `Operators` says who decides
- `CanaryRule`: which version may become a canary; the handler and `RoleDetails` ask it
- `VersionCost`, `RoleWork` (values): what the counted runs of a version cost, and what a role did in one work item
- `PublishAgentVersionsCommand`, `FindRunModelQuery`: further ways in, each in its own `application.<use case>` package
- `AgentVersionRepository`, `AgentPinRepository`, `ReleasedVersions`: outbound ports, in package `domain.port`
- `StartCanaryCommand`, `WithdrawCanaryCommand` (both fail with a `CanaryRejection`), `JudgeCanariesCommand` (pushed by `CanarySweep` of the control plane), `MarkRoundsUsedCommand`, `FindAgentCanariesQuery` (`CanaryRecord`); port `AgentCanaries`
- `ReleaseRule`: which version may be released or become a canary; both handlers ask it
- `ReleaseAgentVersionCommand`, `FindAgentsQuery` (`AgentRoleStatus`), `FindAgentReleasesQuery` (`ReleaseRecord`): releasing versions and reading what is released
- `Run`, `RunStatus`: aggregate root that owns the lifecycle of a run
- `ModelCall`: aggregate root for one answered model call, with a `ModelUsage` per model that attempted it and the `Redaction`s (place and kind, once each) of its new turns
- `ModelCallContent`: what a model call said (JSON bytes, attempt, position of its first turn, work item), or why it is missing; `ModelCall.content()` is null without one, and the event never holds it
- `Transcript`: read model of a run, attempts with their entries; `TranscriptRepository`: outbound port that reads it, notes when work items ended and deletes expired content; `FindTranscriptQuery`, `RecordWorkItemEndCommand`, `DeleteExpiredTranscriptsCommand`: its way in
- `ModelUsageRecordedEvent`: recorded by `ModelCall`
- `ToolCall`: aggregate root for one tool call of an attempt, without any content; records `ToolInvokedEvent` when it is denied or finishes
- `TranscriptReadEvent`, `RecordTranscriptReadCommand`: `Run.transcriptRead` records who read a transcript; the controller pushes it before it answers
- `ContextPack` with `ContextPart` and `ContextInclusion`: what one attempt was given about its repository, without content. `RecordContextPackCommand` (refused unless the run holds that attempt; a repeat changes nothing), `FindContextPacksQuery` (answers `RecordedContextPack`s), port `ContextPackRepository`
- `RunStartedEvent`, `RunCompletedEvent`, `RunFailedEvent`, `DefectsFoundEvent`: recorded by `Run`; in package `domain.event`
- `AttemptEndedEvent` (run, attempt): recorded by `Run` when a claim replaces an attempt, when a run ends (also failed, by `giveUp`) and when a claimed run is cancelled; none for a first claim or a queued run. It does not go to the outbox and has no published form: the persistence adapter stores it as a pending removal of a sandbox
- `SandboxRemovalRepository`: outbound port, in package `domain.port`; `takeDue` takes the next due removal and moves it 30 seconds ahead, `removed` notes a successful one (`PendingRemoval` is its value). `RemoveSandboxesCommand` and its handler take due removals one at a time and stop at the first failure
- `RequestTrialCommand`, `RequestRunCommand`, `ClaimRunCommand`, `FailExhaustedRunsCommand`, `RenewLeaseCommand`, `OpenWorkspaceCommand`, `FinishRunCommand`, `CancelRunsCommand`, `FindTokenGrantQuery`, `FindChangesQuery`, `ImportChangeCommand`, `RecordModelCallCommand`, `FindUsageQuery`, `FindRunCostQuery`, `FindWorkItemCostQuery`, `FindStageResultsQuery`, `AdmitToolCallCommand`, `FinishToolCallCommand`, `RecordEgressCommand`, `SweepToolCallsCommand`: the way in, each with its handler; each pair in its own `application.<use case>` package
- `RunTask`, `RunOutcome`, `RunChanges`, `StageReport`, `RunClaim`, `TokenGrant`, `UsageReport`, `Cost`, `RunCostReport`, `StageResultsReport`, `RiskClaim`, `ToolCallAdmission`: values they carry
- `EgressRequestRepository`: outbound port that stores requests that left a sandbox, ignoring a repeated run, attempt and sequence; `RecordEgressCommand` stores them with or without a tool call (the REST adapter pushes it after a tool call finished)
- `SandboxCleaner`: before it destroys a sandbox, `destroy` stores the requests that its proxy still holds (`drainEgress`, also called by `FinishRunCommandHandler` before the changes are collected; a failed read is logged and blocks nothing). It destroys sandboxes that no claim needs, notes a successful removal with `SandboxRemovalRepository`, and says in its log that a failed one is tried again; `destroy` tells whether it worked and never throws
- `RunTimeline`: outbound port that hears when attempts and runs end, for traces; in package `domain.port`
- `RunRepository`: outbound port; it also publishes the events that a run recorded; in package `domain.port`
- `ModelCallRepository`: outbound port; stores a call once and publishes its event; in package `domain.port`
- `ToolCallRepository`: outbound port; stores tool calls and, apart from them, the results that a repeated call is answered with; `inAttempt` holds a lock on an attempt; in package `domain.port`
- `RunToken`: creates and hashes run tokens
- `ProducedType`, `ReportShape`, `ChangeRef`: the type that an agent version produces (default `report@1.0.0`), the type of a claim with its schema, and a reference to a change set
- `StageReports`, `RunArtifacts`, `ArtifactContents`, `ArtifactNames`: read and write the artifacts of runs and their JSON
- `FindImportedChangesQuery`: the change that delivery imported last
- `ReportDetails` and `FindAgentReportsQuery`: the latest reports with findings, suggested tests and verdicts on earlier findings

- `TaskMerge` (aggregate; `TaskMergeStatus`): brings the change of one run of a task into that of the work item, with attempts like a run; `TaskMergedEvent`, `TaskMergeConflictEvent`, `TaskMergeFailedEvent`; port `TaskMergeRepository`; `RequestMergeCommand`, `MergeNextTaskCommand` (pushed by `MergeSweep` of the control plane), `FindStartingMergeQuery` (`StartingMerge`); `TaskChanges` finds the sides of a merge
- `RunStart`: the pinned state of a run of a task (commit, change set, hash, and the merge whose conflict it resolves); `RunTask.planTask` and `artifactStage()`
- `PlanDetails`, `PlanRules` (what the schema of a plan cannot say) and `FindPlanQuery`; `ConflictMarkers` finds markers in the lines that a patch adds
- `Specifications`, `SpecificationDetails`, `CriteriaCoverage` and `FindSpecificationsQuery`: the versions of a specification, and which tests cover each criterion according to the Tester
- `RunPurpose` (`WORK`, `TRIAL`, `PROPOSAL`), `RequestProposalCommand` and `ProposalEndedEvent`; `ScopeProposalDetails`, `ScopeProposalRules` (what the schema of a proposal cannot say) and `FindScopeProposalQuery`

## Rules

- Does not depend on `asf-agent-execution-api`; adapters translate. It uses `asf-knowledge-api` (`ArtifactStore`, `ArtifactTypes`) for what runs produce, and `asf-quality-api` to ask before a release.
- A report and a change set are artifacts: `FinishRunCommandHandler` stores them (`RunArtifacts`) before it ends the run, with an ID that follows from run, attempt and type, so a repeated report stores nothing twice. A report that the store rejects fails the run with the schema error as its reason and stores no change set. `ImportChangeCommandHandler` stores an imported change as a change set of the stage `delivery`, without a run. A change set is written as `change-set@2.0.0` (the content is the patch, `baseCommit` and `threeWay` are attributes); `ArtifactContents` also reads `1.0.0`, JSON that earlier releases stored. A `Run` holds no changes.
- `StageReports` is the one reader of artifacts: `FindStageResultsQuery` (the latest report of each stage), `FindChangesQuery` and `FindTokenGrantQuery` (only the reference) use it, and `ClaimRunCommandHandler` hands the run every report of earlier rounds (`history`) with the schema of the type its agent version produces. Nothing here reads `run.output`.
- `FindStartingChangeQuery` serves a change set only to the holder of the live token of that attempt of that run.
- A version with `changes: discard` (`ChangePolicy`, `collect` when absent) has only its report kept: `FinishRunCommandHandler` never asks its sandbox for changes, so the next stage starts from the change that the run started from.
- `ArtifactContents.reportText` adds the `findings` of a `report@2.0.0` as text after its `output`, so later runs, gates and pull requests get them with the report; the text of a defects outcome is made the same way. A finding with a line below 0 or without a problem fails the run.
- A `specification` is no report: `ArtifactNames.HISTORY` leaves it out, so no later run finds it among the claims of agents. What its schema cannot say (a summary, at least one criterion, texts, unique IDs) is checked in `ArtifactContents.specificationProblem`; a run that breaks it, or that reports defects in place of a specification, fails and stores nothing.
- The coverage of a version comes from the latest report after it and before the next one, by a `report@4.0.0` or by a role of which some version reports on criteria. It is null before that. Unknown IDs count for nothing, a claim without a test is not covered, and of two claims the worse counts. It is a claim of an agent and holds nothing.
- A plan is checked against the approved specification when its run ends (`PlanRules`): 1 to 12 tasks, short unique IDs, known dependencies, no circle, every criterion served. It is stored with the base commit of its sandbox, so a run that opened none is refused; its changes are discarded. `AgentCatalogue` requires `changes: discard` and a context pack of every version that produces a plan.
- `RequestRunCommandHandler` pins a run of a task when it is stored: to the newest change set or, before the first merge, the commit of the plan; for a conflict, to the change that the task conflicted with. Every attempt uses it. Runs without a task start from the newest change set, as ever.
- `MergeNextTaskCommandHandler`: if nothing was merged since the task started, its change becomes that of the work item, without a sandbox. Otherwise Git merges in a fresh sandbox. The result is stored in the transaction that ends the merge, so a withdrawn or replaced attempt stores nothing. A rejection fails the merge at once; other trouble is tried again up to `asf.task-merges.max-attempts`.
- The sandbox of a merge has the ID of the merge in place of a run. Every attempt that ends records `AttemptEndedEvent`, so its removal follows the same rules.
- A change set that a merge wrote names the run of the task and attempt 0; those of runs count from 1.
- A run that resolves a conflict fails if it leaves markers in a file that was in conflict, or never opened its sandbox: taken for a run without changes, it would lose the task.
- `ClaimRunCommandHandler` gives a run of a task no report of another task. Later stages and gates get the latest report of each task.
- `CancelRunsCommand` withdraws the pending merges too.
- A version that names no `produces` produces `report@1.0.0`; `PublishAgentVersionsCommandHandler` refuses a version whose type is not published.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).
- An agent version may set `context.tokens` (1,000 to 50,000), the limit of the context pack of its runs; without it `contextTokens` is 0 and they get none.
- A version that a person publishes takes rules, `produces` and `changes` from its base, so what workflows and suites were checked against at startup stays true. Its number has a last part of 1000 or more (`AgentVersionNumber.nextOfPortal`), which a new folder must not have.
- A version widens its role unless one single approved version has all of its tools. Then it waits for a second operator, and `PublishedVersion.whyNotUsable` keeps it from releases, canaries, evaluations and trials: whatever gives work to a version must ask it.
- A published version never changes: publishing a version whose content hash differs fails, and nothing of that publication is stored. One invalid definition publishes none.
- Definitions are checked against `ToolCatalogue` of `asf-tool-gateway-api`, and their model against the priced models that the runtime passes in: a model without a price would count as free against every budget.
- A work item keeps one version per role: the first `RequestRun` of the role pins the released version of the role, or that of a canary, in the transaction that creates the run; later runs take the pin, also when its folder is gone.
- Releases are only added; the highest `sequence` of a role is its released version, and `ReleasedVersions.add` refuses a second release with the same sequence. Publication releases the highest version of a role that has no release, with no person and no event. A version that was never released must pass its evaluation if its role has a suite (`AgentEvaluations` of `asf-quality-api`), and otherwise needs a reason.
- A canary keeps the limits that it started with and ends once. `AgentCanaries.end` and the release of its version store nothing if it had ended meanwhile: whoever came second is refused. `RequestRunCommandHandler` asks for a running canary that covers the repository before it takes the released version, and notes it on the pin; trials and proposals ignore canaries.
- The actions of `RoleDetails` come from the rules that the commands themselves ask (`ReleaseRule`, `CanaryRule`, `PublishedVersion`, `AgentEvaluations.whyNotEvaluated`). Never write such a condition a second time.
- A comparison counts only work items that ended (`WorkOutcomes` of work management) and have a counted run, on both sides alike, names no winner, and leaves out what it does not know, with a number.
- `Run.endedAt` is set once, by whatever ends the run.
- `AgentCanaries` alone says what counts for the figures of a canary, the cost of a version and the comparison: runs of the role in work items with its pin that succeeded, found defects, or failed with the cause `AGENT` and without `question`. Everything else does not exist for it, also in the cost. A pin marked by `MarkRoundsUsedCommand` makes a counted work item blocked.
- `RunOutcome.Failed.question` says that the agent answered `blocked`, which is how it asks people. Its cause stays `AGENT`, which is what evaluations go by.
- A new version whose `changes` differs from that of the released version of its role is not published: which roles keep their changes belongs to the role.
- A trial is a run without a work item: its task names the trial instead. It starts from an imported change with the commit and an empty patch, and ends with `TrialEndedEvent` alone, so that no workflow reacts. Cancelling it ends it without an event.
- A proposal is a run without a work item too: its task names the proposal and no repository, it pins no version, and it ends with `ProposalEnded` in place of the events that start workflows. Its agent has no tools, so no sandbox ever opens. Its budgets are the default ones, by the ID of the proposal.
- A specification of a work item with a requirement must keep the IDs of the criteria that it implements, or its run fails.
- A failed run says whose failure it is (`FailureCause`): `AGENT` for a report that breaks its schema or a change that is refused, and what the worker reports; `FACTORY` for exhausted leases.
- State changes go through `Run` methods. What a claim asks for is guarded by `Run.isHeldBy` (attempt and status `RUNNING`): keep that guard.
- Only the hash of a token is stored.
- Admitting a tool call counts every stored call of the attempt, denied ones too. A repeat of a call ID is answered from the first call and neither counted nor stored: `Replay` if it finished with a result, the same denial if it was denied, `Unknown` otherwise. A call without a call ID is never replayed.
- The limit comes with the command, from the grant that the tool gateway got.
- A result is stored only while its attempt runs. The handlers that end an attempt (`finish`, `claim`, `failexhaustedruns`, `cancel`) delete its results; `SweepToolCallsCommand` removes what is left and records calls without an outcome as `UNKNOWN`.
- A run that succeeded or found defects may carry a `RiskClaim`; a failed one claims nothing. The highest claim of a work item counts, also one of an earlier run.
- Transcript content is written with its `ModelCall` in one transaction, so a repeated report leaves one entry. Reading leaves out content of work items that ended longer ago than the retention (the handlers get the retention and a clock), whether or not it was deleted; the first time a work item ended stays; blocked and paused work items have not ended, so their content stays.
- `ModelCall` is not part of `Run`: usage is accepted whatever the state of the run, without its lock.
- A run ends `SUCCEEDED`, `FAILED` or `DEFECTS_FOUND`. A run that found defects keeps its report and changes like one that succeeded.
- On success or found defects the changes are read from the sandbox, never taken from the agent, unless the agent version discards them. A `REJECTED` collection fails the run; other sandbox errors leave the run open so it can be reported or claimed again.
- Claiming a later attempt leaves the sandbox of the previous one to the pending removals: a removal inside the claim would spend the new lease before the worker holds it. A claim never fails a run: `FailExhaustedRunsCommandHandler` (pushed at an interval by `ExhaustedRunSweep` of the control plane, whether or not a worker asks for work) fails runs whose last allowed attempt lost its lease, and then, after the update and for each run, destroys the sandbox of that attempt, also when no workspace was opened. A removal that fails is recorded and tried again: see the next rule.
- Every `AttemptEndedEvent` becomes a row of pending removals in the transaction that ends the claim, so a failed removal, a restart or a claim whose workspace was never opened loses nothing. The handlers that end a run still try at once; `RemoveSandboxesCommandHandler`, pushed by `SandboxRemovalSweep` of the control plane every `asf.sandbox-removals.sweep-interval` (15s), removes what is due. A removal that succeeds less than two minutes after the claim ended keeps its row until then and is repeated once, for a sandbox that was still being created. Sandboxes of claims that ended before this existed expire as before.
- The handlers tell `RunTimeline` after the change is stored, once for each change: `claim` (a replaced attempt), `failexhaustedruns` (the last attempt and the run), `finish` and `cancel`. `Run` keeps `queuedAt` and `claimedAt` for it; both may be null.
- `FindChangesQuery` answers with the newest change set across the stages, produced by a run or imported (`importChange`, once per import ID). The next run starts from it.
- Cancelling ends queued and running runs without an event and then destroys the sandbox of the current attempt. A `CANCELLED` run has no result.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-knowledge-api`, `asf-quality-api`, `asf-work-management-api` (also `WorkOutcomes`), `asf-execution-api`, `asf-tool-gateway-api`, `commons-core`, `jackson-databind`
- Used by: `asf-agent-execution-adapter-api`, `asf-agent-execution-persistence`, `asf-agent-execution-rest-api`

## Tests

`./mvnw test -pl asf-agent-execution/asf-agent-execution-core -am` (`RunTest`, `SandboxCleanerTest`, `RemoveSandboxesCommandHandlerTest`, `FinishRunCommandHandlerTest`, `CancelRunsCommandHandlerTest`, `RecordModelCallCommandHandlerTest`, `AdmitToolCallCommandHandlerTest`, which also covers finishing, `SweepToolCallsCommandHandlerTest`, `PublishAgentVersionsCommandHandlerTest`, `RequestRunCommandHandlerTest`, `PublishAgentVersionCommandHandlerTest`, `ApproveAgentVersionCommandHandlerTest`, `ToolScopeTest`, `CanaryComparisonTest`, `FindAgentRoleQueryHandlerTest`, `FindAgentDecisionsQueryHandlerTest`, `AgentCanaryTest`, `StartCanaryCommandHandlerTest`, `WithdrawCanaryCommandHandlerTest`, `ReleaseAgentVersionCommandHandlerTest`, `FindTokenGrantQueryHandlerTest`, `FindStartingChangeQueryHandlerTest`, `ImportChangeCommandHandlerTest`, `SpecificationsTest`, `ArtifactContentsTest`, `StageReportsTest`, `MergeNextTaskCommandHandlerTest`).
