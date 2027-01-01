# asf-project-workflow-core

Workflow definitions: what makes one valid, and which versions are published. Projects: their settings, who has access, and what they may choose.

## Contents

- Package `domain.model`: `WorkflowDefinition`, `Stage`, `Rework`, `Gate`, `Exit`, `Tasks` (how many tasks of a plan run at a time), `WorkKind` (the kinds of work, each with its setting and the result it needs) (values); `Exit` is validated: known checks and severity, a percentage, and a rework stage
- `WorkflowCatalogue`: checks what the files declare (`DeclaredWorkflow`) against the known roles (`AgentRoles`: all, those that keep changes, those that write a specification, those that write a plan, and those of which only some versions do either), and picks the current version; `InvalidWorkflowException` names file and stage
- `WorkflowDefinitionCheck` (`WorkflowProblem`): the rules about a definition that depend on the agents, for files and for drafts
- `ChoosableVersions`: what projects can follow: the versions of the files, and those from the portal (`WorkflowPublication`) that are not retired and that the agents still fit
- `WorkflowWalks` (`Demands`, `Walk`): outbound port that finds every way through a definition; `ProjectFloor.demands` says what the policy and a class demand
- `WorkflowText`: outbound port that writes a definition as a definition file
- `PublishWorkflowsCommand`, `FindCurrentWorkflowQuery`, `FindWorkflowQuery` and their handlers, each pair in its own `application.<use case>` package
- `WorkflowDefinitionRepository`: outbound port, in package `domain.port`
- `WorkflowDescription`: what a file says to people about its version. The catalogue holds it, and it is never published

Drafts and portal versions:

- `WorkflowDraft` (with `DraftContent`, which may be incomplete), `DraftDefinition`, `DraftChecks` (`DraftCheck`), `ControlDifference` (what has less control), `RecentComparison` and `RecentSample` (what a draft would have meant for work that ended), `WorkflowVersionReader`
- `SaveWorkflowDraftCommand`, `DeleteWorkflowDraftCommand`, `PublishWorkflowDraftCommand`, `RetireWorkflowVersionCommand` (refused with a `WorkflowRefusal`), `SettleWorkflowCommand`, `FindWorkflowDraftQuery`, `FindWorkflowDraftsQuery`, `CheckWorkflowDraftQuery`, `FindWorkflowVersionQuery`, `FindWorkflowVersionsQuery`
- Ports `WorkflowDraftRepository`, `WorkflowPublicationRepository`, `WorkflowPublications` (publishing and retiring, each all or nothing)
- Publishing keeps no result of an earlier check. A walk or comparison never stores anything, and the comparison never keeps a draft from being published.

Projects:

- Package `domain.model`: `Project` (aggregate root with a revision), `ProjectKey`, `ProjectSettings` (everything that can change), `ProjectBudget`, `ProjectChange` (one setting with old and new value), `Person`, `ProjectDraft`. `Project` records `ProjectSetUpEvent` and `ProjectChangedEvent`
- `ProjectRepository`, `ProjectDraftRepository`, `People` (the users, implemented by the runtime): outbound ports
- `ProjectAccessPolicy`: the one place that decides who sees which project and whose approver role counts there
- `ProjectChecks`: every rule about the settings (`ProposedProject`), each `ProjectProblem` with its `SetupStep`; `ProjectFloor`: what the policy, the risk class and the workflow ask for together
- `ProjectReader` (`ProjectDetails`), `TemplateReader` (`WorkflowTemplates`): what people read
- `SetUpProjectCommand`, `ChangeProjectCommand` (refused with a `ProjectRefusal`), `CheckProjectQuery`, `FindProjectQuery`, `FindProjectsQuery` (`ProjectsOverview`), `FindPeopleQuery`, `FindWorkflowTemplatesQuery`, `SaveProjectDraftCommand` (`DraftRejection`), `DeleteProjectDraftCommand`, `FindProjectDraftQuery`: for people
- `FindProjectOfRepositoryQuery`, `FindProjectOutlineQuery` (`ProjectOutline`), `FindProjectAccessQuery`, `FindApproverRolesQuery`, `FindRiskClassesInUseQuery`: for other contexts
- `IterationRules` and `ReleaseRules` (of a definition), `IterationSettings` (of a project) and `ProposedIterations`; `FindMaySubmitQuery`
- `AutomaticMerge` (the setting of a project: highest tier 0 or 1, share of merges that people review) and `ProposedAutomaticMerge`
- `AutomaticMergeFit`: the one rule about which versions a change can be merged with without a person (the checks `secrets`, `code`, `dependencies` and `tests`, and for tier 1 a last stage whose agent keeps no changes); `FindAutomaticMergeFitQuery` for other contexts
- `WeakeningRight`: the refusal of a change that weakens a project to somebody without the approver role `security`

## Rules

- A published version never changes: publishing other content under it fails, and then nothing of that call is stored.
- Two definitions are the same if their content is, whatever their files look like.
- New work follows the highest version by number among the files, not among the stored ones.
- A version whose last number is 1000 or more comes from the portal (`WorkflowVersionNumber`): a new file with one is refused.
- What a project may choose is asked of `ChoosableVersions`, never of the catalogue.
- A setting that is not supported must be refused, never ignored.
- The default project is a rule and never stored: `ProjectOutline.ofDefault`. The key `default` is reserved.
- An approver role counts in a project if the user configuration gives it **and** the project assigns it. For what concerns every project, such as the right to weaken one, only the user configuration counts.
- Only a person with the approver role `security` changes the risk class or takes a repository out (`ChangeProjectCommandHandler`). The role is fixed there; no setting may replace it.
- A new rule about settings belongs in `ProjectChecks`, so that the setup, saving, the page of a project and the log of the start all follow it. The database alone decides about a repository that two projects want at once.
- What a project lacks later (another policy, a removed user) is shown and logged, and never enforced: work waits at its gate.
- While an iteration of a project runs or is in review (`IterationApi`), `ChangeProjectCommandHandler` refuses another workflow version or mode. Other settings can change.
- A change without `iterations` keeps what the project has, so that a client from before changes nothing.
- A change without `automaticMerge` keeps it too, and `enabled: false` removes it. Allowing it, raising its tier and lowering the share weaken the project; the setup needs the same right. It needs a member who approves as `code-owner` and a version that fits its tier; a repository in which nothing can merge is a warning.
- Does not depend on `asf-project-workflow-api`; the adapter translates.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).
- A definition has a `result` (`change`, the default, or `review`). A review has no `rework`, `exit` or `gate`, and no agent that keeps its changes. The catalogue picks the current workflow of each `WorkKind` (only that of intents must have a file) and refuses one with the wrong result. That of requests for tests must require the check `test-only` in a stage and have no agent that keeps its changes after it.

- A gate or the rules of iterations can ask for signatures (`signature`), false in every version from before. Then `ProjectChecks` wants a member with a password (`Person.canSign`) for each role that must sign, and `ControlDifference` counts a dropped one.
- `release` of a definition names the approver roles of releases; only one that results in a change and has a specification can have it. `ProjectChecks` wants a member for each role, warns when no repository delivers pull requests, and `ControlDifference` counts weaker rules.
- `Gate.REQUESTER` is a built-in approver: only of the first stage, alone and from tier 0 (`WorkflowDefinition`), and only if every version of the agent of that stage writes a specification and has its changes discarded (`WorkflowCatalogue`). A stage with such an agent needs exactly this gate.
- A stage with `tasks` needs a plan from the stage right before it and a stage after it, and nothing from it on, `feedback-to` included, returns to the plan or before it: `WorkflowDefinition` checks what a definition alone shows, `WorkflowCatalogue.plan` what depends on the agents. A planning stage has no `gate` and no `exit`.
- `feedbackTo` names a stage of a definition that results in a change. It is null, not the first stage, where a file names none, so that definitions from before stay equal to their files.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-governance-api` (`ActivePolicy`), `asf-quality-api` (`CoverageSupport`), `asf-execution-api` (the names of the repositories), `asf-change-delivery-api` (which repositories deliver pull requests), `asf-work-management-api` (`IterationApi`, `RecentWork`), `asf-agent-execution-api` (`RunCosts`), `commons-core`
- Used by: `asf-project-workflow-adapter-api`, `asf-project-workflow-persistence`, `asf-project-workflow-rest-api`, `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-project-workflow/asf-project-workflow-core -am` (`WorkflowCatalogueTest`, `PublishWorkflowsCommandHandlerTest`, `FindWorkflowQueryHandlerTest`; `ProjectTest`, `ProjectQueriesTest`, `ProjectChecksTest`, `ProjectSetupTest`).
