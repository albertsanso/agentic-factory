# asf-governance-core

The `Budget`, `Gate` and `PolicyActivation` aggregates, the policy, the risk assessment and their use cases.

## Contents

- `Budget`: aggregate root for the budgets of one work item (`BudgetAmounts`: for the work item and for each run) and the runs it announced as exceeded; in package `domain.model`
- `BudgetExceededEvent`: recorded by `Budget`; in package `domain.event`
- `BudgetRepository`: outbound port; it also publishes the events a budget recorded; in package `domain.port`
- `RiskRules` with `RiskRule` and `LargeChange`; `RiskAssessment` with its `Risk` and `RiskReason`; in package `domain.model`
- `AssessedFile`: what an assessment keeps of a changed file, its path and the numbers of its lines
- `Policy` (`PolicyVersion`, `RiskRules`, the approvals, `RiskClass`es, `PolicyExample`s), `PublishedPolicy`, `PolicyDecision`; `PolicyActivation`: aggregate root, one activation of a version, numbered; in package `domain.model`. It records `PolicyActivatedEvent`
- `PolicyEngine`: outbound port that evaluates a policy; `PathRulesEngine` implements it here, with path patterns and thresholds. `PolicyRepository`: outbound port of the versions and activations, both only added
- `ProjectRequirements`: what the project of a change adds to the policy; `ProjectBudgets`: the budgets of a work item that has none yet
- `MandatoryRules`, `PolicyExamples`: what keeps a version from being published
- `PublishPoliciesCommand`, `ActivatePolicyCommand` (refused with a `PolicyRefusal`), `FindPoliciesQuery`, `FindPolicyQuery`, `FindPolicyComparisonQuery` (`PolicyComparer`, `PolicyComparison`), `FindPolicyActivationsQuery`, `FindActivePolicyQuery` (`ActivePolicyDetails`): the way in to policies
- `RiskAssessor`: computes the risk of a change and of an agent's claim by a policy, from the files that `PatchReader` of the kernel reads, and judges a stored one again (`replay`)
- `RiskAssessmentRepository`: outbound port; one assessment per run; in package `domain.port`
- `AssessRiskCommand`, `FindRiskQuery`: the way in to assessments
- `CheckBudgetCommand`, `SetBudgetCommand`, `FindBudgetQuery`, `FindRunBudgetQuery` (the budget of each run of the work item of a run, and its cost): the way in, each with its handler in its own `application.<use case>` package
- `Gate`: aggregate root for one wait on people, with its `Decision`s, `GateStatus` and `Evidence`; in package `domain.model`
- `GateSubject`: whether a gate is about a change or a specification; in package `domain.model`
- `FindWorkItemSpecificationsQuery` (`SpecificationVersion`): every version of a specification with who approved it
- `GateRequestedEvent`, `GateDecidedEvent`: recorded by `Gate`; in package `domain.event`
- `GateRepository`: outbound port; it also publishes the events a gate recorded; `Approvers`: the approver roles of a user in the project of a work item, and all of them for policies, implemented by the runtime
- `OpenGateCommand`, `WithdrawGatesCommand`, `ApproveGateCommand`, `RequestGateChangesCommand`, `FindGateQuery`, `FindWorkItemOfGateQuery` (for the separation of projects), `FindWorkItemGatesQuery`, `FindDecidableGatesQuery`: the way in to gates
- `FindGateOutlineQuery` (`GateOutline`, without comments), `FindGateDecidersQuery` and `CheckGateAccessQuery`: what `GateDecisions` rests on
- `FindGateRecordQuery` with `GateHistory`: the assessment and decided gates of a work item
- `GateDetails` also lists those authors and says whether the person who asks can decide (`Decidability`); `GateReader` composes it.
- `FindTiersQuery`: the latest tier of many work items, in one query
- `FindEndedWorkQuery` (`WorkEnd`), `FindWorkEndsQuery`, `FindReworkRoundsQuery`, `FindLastBlockedQuery` and `FindReturnedWorkQuery`: what figures about work need of the journal and the gates, each in one lookup. `JournalTypes` has the names of the entries that they read; `AuditEventsTest` of the control plane holds them to those that are written
- `ProvenanceComposer`: composes the `Provenance` of a work item, for both provenance queries
- `AuditEntry` (with `ActorSource` and `StoredAuditEntry`): one line of the journal, written once; `AuditEntryRepository`: outbound port that can only append and read; `RecordAuditEntryCommand`: the way in. It holds names and fixed fields, never content
- `BudgetStatus`, `BudgetView`, `BudgetRejection`, `GateDetails`, `GateRejection`, `AuditEntryDetails` (in place of the `AuditEntry` aggregate): values they answer with
- `AutomaticMergeSwitch` and `MergeSample` (aggregates, in `domain.model`), with `AutomaticMergeSwitchRepository` and `MergeSampleRepository`
- `AutomaticMergeRule` (pure): every condition of governance for a merge without a person, all reasons at once; `DecideAutomaticMergeQuery` reads the facts for it
- `StopAutomaticMergingCommand`, `ResumeAutomaticMergingCommand`, `FindAutomaticMergingQuery`, `DrawMergeSampleCommand`, `DecideMergeSampleCommand` (refused with a `MergeRefusal`), `FindMergeSampleQuery`, `FindMergeSamplesQuery`, `FindMergeReviewsQuery`

## Rules

- The stop is read from storage at each decision, never cached. The tier of a merge is the higher one of the stored assessment and of the active policy, and no project or policy lets a tier above 1 merge. Whatever is unknown holds the merge.
- Only a person with the approver role `code-owner` in the project, never the requester, reviews a drawn merge, once. The description of a defect never leaves governance in an event.
- The brief of a campaign is a specification without a run: no gate is about it, and its approver and time are those of the start of the campaign.
- Stores no cost: it asks `RunCosts` of agent execution each time.
- The budget of a work item is stored at its first check, with those of its project or the defaults of that moment, or earlier when a person sets it. A later change of either does not reach it.
- A used up budget of the work item is named before that of the run.
- A replay has the run budget of the work item whose run it repeats, as it is at its first check, for the run and in all, stored under its own ID.
- The tier rests on the patch that people approve, not on a second source. A patch that does not parse completely is tier 3; never let the reader leave a file out.
- A claim of an agent only raises the tier. The order of the rules has no meaning: the highest matching one wins.
- An assessment is stored under its run and never changes, so that a repeated step of a workflow reads the same tier and roles. It names its policy version, null for one from before versions, which requires no role.
- An assessment holds no line of a change. The comparison of policies replays it, so keep in it what the engine needs.
- The active policy is read from the repository at each assessment, never cached, so an activation needs no restart. Without one the assessment fails, and nothing may take a tier in its place.
- A risk class only adds: one that names a role from a higher tier on than every change needs it is refused. An assessment whose class the active policy does not define fails, and the work is blocked. An activation is refused if it lacks the class of a project.
- The comparison judges each work item by the class of its assessment, leaves out what the project added by itself, and names work items only to those who see every project or have the role `security`.
- `MandatoryRules` is code: never let configuration change it. It compares the text of patterns. Adding to it must not stop the start because of a published version, so only new versions and activations are checked; say so in the upgrade notes.
- The role that activates a policy, `security`, is fixed in `ActivatePolicyCommandHandler`. A rule that a policy does not name (unreadable changes, claims of agents) is in `RiskAssessor`.
- A gate is about a specification if its run stored one (`OpenGateCommandHandler`), whatever the workflow definition says. Then only the requester decides, for the built-in role `requester`; roles and commits do not matter. This is the one exception to the next rule, and it must never rest on configuration.
- The requester of the work never decides a gate about its change, a role needs one approval, and each approval of a gate comes from another person. Nothing switches this off. Neither do those who authored or committed a commit that people pushed to the change (`ChangeDeliveryApi.authors`, compared with the GitHub login that `Approvers.loginOf` gives, without regard to case); an approver without a login cannot decide a change that holds such commits.
- `Gate.decidableBy` is the one rule of who can decide: the list of gates, `decidable` of a gate, the deciders that channels tell and the decisions follow it.
- `ApproveGateCommand` and `RequestGateChangesCommand` do not check access to the project: over HTTP `ProjectSeparation` does, and whoever else pushes them asks `CheckGateAccessQuery` first.
- A decision must name the digest of its gate: that of the change, or the SHA-256 of the specification. A closed gate takes no decision.
- Decisions belong to a version of a specification by its run and not by its digest: two versions can have the same text.
- The provenance names the plan of a work item with its tasks and their runs, and each run its task and whether it resolved a conflict. What the work item waits for while tasks run has the ID of a run and is none: it can have an assessment and a gate, and the provenance never shows it as a run.
- The provenance names the requirement, its version and criteria of a work item that implements one.
- `ProvenanceRecords` (adapter in `-adapter-api`) gives other contexts the same JSON as the API, for audit packs.
- It names the release that holds the change with its approvals (`ReleaseRecords`); merged work of a project with releases that is in none says `NOT_RELEASED`, and no link is missing.
- The approval in the provenance is that of the change; gates about a specification are listed with their subject.
- The evidence is copied when the gate opens. Later runs do not change it.
- The handler of a decision asks `Approvers` for the work item of the gate; it never takes roles from the caller. Use `rolesOf(user)` without a work item only for what concerns every project.
- The journal is appended in the transaction of what it records (`OutboxRecorder` of the control plane); `append` is `MANDATORY` and repeating an event ID writes nothing.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).
- A gate needs signatures if the stage of the workflow version of its work item says so (`OpenGateCommandHandler`); it is stored with the gate. Then `Gate.approve` refuses an unsigned approval for every role (`SIGNATURE_REQUIRED`) and stores what the signature means with the decision. A request for changes needs none. A core never sees a password: whoever pushes `ApproveGateCommand` with `signed` has checked it.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-quality-api` (the findings in the evidence of a gate), `asf-agent-execution-api`, `asf-work-management-api`, `asf-change-delivery-api`, `asf-project-workflow-api` (`Projects`), `commons-core`
- Used by: `asf-governance-persistence`, `asf-governance-rest-api`

## Tests

`./mvnw test -pl asf-governance/asf-governance-core -am` (`BudgetTest`, `CheckBudgetCommandHandlerTest`, `BudgetOfAWorkItemTest`; `GateTest` for every decision of a gate and its evidence; `RiskAssessorTest` and `PatchReaderTest`, which make patches with a real `git`; `PolicyTest`, `PublishPoliciesCommandHandlerTest`, `ActivatePolicyCommandHandlerTest`, `FindPolicyComparisonQueryHandlerTest` and `AssessRiskCommandHandlerTest`).
