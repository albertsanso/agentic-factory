# asf-control-plane-runtime

Spring Boot process, port 8080: all authoritative state and the orchestrator.

## Contents

- `ControlPlaneApplication`
- `BusConfiguration`: registers every command and query handler
- `ContextConfiguration`: the `api` implementations that contexts use, and the identity with which the process calls the execution process
- `OrchestratorConfiguration`: the delivery workflow and event subscriptions
- `ArtifactTypeConfiguration`, `ArtifactTypeFiles`: read `config/artifact-types` (`ASF_ARTIFACT_TYPES_DIR`), `<type>/<version>.json`, one JSON Schema per version of a type; published before the agents, which name them with `produces`
- `AgentConfiguration`, `AgentFiles`: read `config/agents` (`ASF_AGENTS_DIR`), one folder per role and version, into the `AgentCatalogue`; also makes the `VersionDrafts` for versions that people publish and says who is an operator (`Operators`)
- `PricedModelsFile`: the model names of the price list (`ASF_MODEL_PRICES_FILE`); an agent version that names another model stops the start
- `WorkflowFileText` writes a definition as a definition file (`WorkflowText`); `OrchestratorWalks` answers `WorkflowWalks` through the query bus
- `WorkflowConfiguration`, `WorkflowFiles`: read `config/workflows`, whose roles must have an agent version, and publish new agent versions and then workflow versions; pass what the agents mean for a workflow (`AgentRoles`), and warn about approver roles that no user has, `requester` left out
- `EvaluationConfiguration`, `SuiteFiles`: read `config/suites` (`ASF_SUITES_DIR`), published after the agents; `EvaluationSweep` moves evaluations on every `asf.evaluation.sweep-interval`, with `asf.evaluation.parallelism` trials at a time, and records `TrialEnded`
- `ChannelsConfiguration`: chat. `ChannelsSettings` reads the token files of Slack and stops the start on a mistake; `ChannelContacts` says from the users file who has an account; the subscriptions of `GateRequested`, `WorkItemBlocked`, `BudgetExceeded`, `PullRequestOpened`, `WorkItemDone`, `PullRequestClosed` and `WorkItemActionTaken` record notices. `NotificationSweep`: claims notices and brings their messages in line on threads of its own (`asf.notifications.sweep-interval`, 1s). `SlackListener`: the Socket Mode connection, opened once the process has started
- `ProjectConfiguration`: `ProjectChecks` and the readers of projects; logs at startup what a project lacks, and holds each workflow version against the repositories whose work follows it (`requireMeasurable`)
- `PlanningConfiguration`: what plans requirements and iterations, and what the figures rest on (`EndedChanges`, `ActiveIterations`). `IterationSweep`: pushes `EndOverdueIterationsCommand` every `asf.iterations.sweep-interval` (`ASF_ITERATION_SWEEP_INTERVAL`, 1m), at a fixed delay
- `ProjectSeparation`: the interceptor that keeps everything below `/work-items/{id}` and `/gates/{id}` from those who have no access to the project, by giving the controller an ID that nothing has It covers what is below `/projects/{key}/` too.
- `ProjectApprovers`: implements `Approvers` of governance and `SecurityApprovers` of quality: the users file says who can approve, and the project of the work who does
- `PolicyConfiguration`, `PolicyFiles`: read `config/policies` (`ASF_POLICIES_DIR`), one folder per version with `policy.yaml` and `tests.yaml`; choose the `PolicyEngine`, and warn about approver roles of the active policy that no user has
- `SecurityConfiguration`: which service and which role of user may do what
- `PortalConfiguration` (`asf-platform-portal`), imported by `SecurityConfiguration`: the web portal and `/session`; `ApiUsers` implements its `PortalUsers`
- `ApiUsers` (roles `requester`, `operator`, `auditor`; an auditor reads what requesters read and transcripts, and with `approves` stops the start; the approver role `requester` is reserved and stops it for everybody): reads and checks `ASF_USERS_FILE` (also the optional `github` login, `password` hash and `slack` member ID of a user, unique, and refused for an auditor), knows the holder of an API token or of a name and password and implements `People` of project workflow
- `RunSpans`: implements `RunTimeline`, writing the run and attempt spans and opening those of claim and report
- `TranscriptSweep`, `TranscriptRetention`: record when work items end (subscriptions to `WorkItemDone` and `WorkItemCancelled`, next to those of the orchestrator), and when trials, proposals and replays do and delete expired transcript content every `asf.transcripts.sweep-interval` (1h); `ASF_TRANSCRIPT_RETENTION` (`asf.transcripts.retention`, 90d) or the interval at zero or less stops the start
- `AuditRecorder`, `AuditEvents`: the `OutboxRecorder` that writes the journal entry of each event in its transaction, and the list of which events become entries and which fields they take, which is also the list of the events that this release knows (`AuditEvents.types`) and has retired (`RETIRED`); `AuditEventsTest` fails for an event that is neither mapped nor excluded
- `PullRequestPoller`: the scheduler that checks every followed pull request every `ASF_GITHUB_POLL_INTERVAL`, one command each, and goes on when one fails. Of several replicas only the holder of the lease `pull-requests` does it, renewed before each one, for twice the interval and at least a minute
- `AbandonedTransitionSweep`: lets `AbandonedTransitions` take over the workflows of a lost replica every `asf.transitions.sweep-interval` (15s), at a fixed rate and under the lease `abandoned-transitions`; it, `abandoned-after` (2m) and `max-takeovers` (5) at zero or less stop the start
- `DeliveryConfiguration`: reads `github`, `base` and `checks` of `config/repositories.yaml` and the GitHub App settings, builds `SourceHost` and `Workspace`, or a refusing host when no repository has `github`
- `ExhaustedRunSweep`: pushes `FailExhaustedRunsCommand` every `asf.exhausted-runs.sweep-interval` (15s), at a fixed rate and not with a fixed delay, so that a removal of a sandbox that hangs does not stop the outbox relay, which shares the one thread of the tasks with a fixed delay; zero or less stops the start
- `SandboxRemovalSweep`: pushes `RemoveSandboxesCommand` every `asf.sandbox-removals.sweep-interval` (15s), at a fixed rate for the same reason as `ExhaustedRunSweep`, to remove sandboxes whose first removal failed and those of a control plane that stopped before it tried; zero or less stops the start
- `MergeSweep`: pushes `MergeNextTaskCommand` on threads of its own (`ASF_MERGE_PARALLELISM`) every `asf.task-merges.sweep-interval` (1s) until no merge is due; a merge that was interrupted is due again after `ASF_MERGE_LEASE`
- `ToolCallSweep`: pushes `SweepToolCallsCommand` every `asf.tool-calls.sweep-interval` (1m); zero or less stops the start
- `CanarySweep`: pushes `JudgeCanariesCommand` every `asf.canary.sweep-interval` (`ASF_CANARY_SWEEP_INTERVAL`, 1m), makes the `CanaryRules` of new canaries from `asf.canary.*`, and marks the roles that `WorkItemBlocked.roundsUsedBy` names; a value out of range stops the start
- `PlatformConfiguration`: clock, outbox relay, failed events and cleanup with their schedules, the `Lease` (released at an orderly stop) and the `StartLock`, JPA scanning, one Flyway history per schema

Campaigns: `CampaignConfiguration`, `CampaignSettings` (`asf.campaigns.*`), `CampaignSweep` and `CampaignSearchSweep`.

## Rules

- `ExternalToolConfiguration` reads `asf.tool-servers-file` (`config/tool-servers.yaml`; without the file there are no servers) and stops the start on a mistake, also a repository that `asf.sandbox.repositories` does not have.
- `PlatformConfiguration` registers `FactoryMetrics`, which looks up costs on a thread of its own.
- Several replicas may run. A new sweep needs the `Lease` only if the rule in `asf-platform-messaging` asks for it; keep nothing in memory that another replica would have to know.
- The executor ID of DBOS is `ASF_EXECUTOR_ID`, or else the host name, which a container keeps when it restarts: such a process recovers its own workflows at once, and every other workflow waits for `AbandonedTransitionSweep`.
- Wiring only, no logic, apart from reading the configuration files above.
- Health is on `ASF_MANAGEMENT_PORT` (9080) without a token (`asf-platform-observability`); ready once started and while the database answers. Tests open no management port unless they set one (`src/test/resources/config/application.yaml`).
- It signs its calls with the private key in `ASF_SERVICE_KEY_FILE` (`.asf/keys/control-plane.key`) and does not start without it.
- It checks every caller: services by the public keys in `ASF_SERVICE_PUBLIC_KEYS_DIR` (`.asf/public-keys`: `agent-worker.pub`, `tool-gateway.pub`, `llm-gateway.pub`), users by `ASF_USERS_FILE` (`.asf/users.yaml`). It does not start with a missing or invalid one.
- Without the Slack token files nothing is inserted in `channels` and nothing connects; the handlers are registered all the same. With them it does not start without `ASF_PUBLIC_URL` and `ASF_PORTAL_DIR`, nor with `ASF_SLACK_API_URL` at a host other than Slack's or this machine, or `ASF_GATE_REMINDER` under 1m. No message names what a token file holds.
- Gate endpoints are open to requesters and operators, not to auditors; governance asks `Approvers` who may decide which gate.
- An operation that a requester may call is below `/work-items/{id}` or `/gates/{id}`, or `SeparationTest` names it with the reason why it reveals nothing of another project.
- A new endpoint needs a rule in `SecurityConfiguration` and in the table of `FirstSliceTest`; without one it answers 403.
- A handler that is missing in `BusConfiguration` shows up as a `NullPointerException` when its message is pushed.
- With `github` on a repository and no valid `ASF_GITHUB_APP_ID` and `ASF_GITHUB_APP_KEY_FILE`, it does not start; the message names the repository and the setting. Nor does it start with `github` and without Git (`GitWorkspace.requireGit`), as each push would be retried like a failure that passes. The key file is read only here.
- A `DeliveryRequestedEvent` is handled by a subscription that pushes `DeliverChangeCommand` and throws on failure, so that the outbox repeats it.
- `ASF_GITHUB_POLL_INTERVAL` under 30 seconds (1 second if `ASF_GITHUB_API_URL` is on this machine, as in the end-to-end tests), and a `checks` that is not a list of names, stop the start and name the setting. `ASF_FEEDBACK_MAX_CHARS` limits one round of feedback.
- `ASF_PORTAL_DIR` without `index.html` and an `ASF_PORTAL_SESSION` under a second stop the start. `ASF_PUBLIC_URL` decides whether the cookie is `Secure`, and with a portal the link in pull requests leads to it.
- A new database schema must be added to the list in `PlatformConfiguration`.
- With an invalid policy version, without any, or with `ASF_RISK_FILE` of earlier releases it does not start, and the message names the file and the rule, or what to do.
- Keep `spring.jpa.open-in-view` off: repositories rely on loading fresh state after they lock a row.
- A new event handler needs a `Subscription` bean.
- Handlers that use another context take its `api` interface with `@Lazy`, as its adapter needs the buses.
- The `knowledge` schema is migrated after `agent_execution`, in that order in `PlatformConfiguration`: its `V2` copies what runs produced before artifacts into artifacts, and `scripts/backfill-artifacts.sql` is the same SQL, for an operator after a rollback (a test keeps them equal).
- Artifact types, then policies, then agent versions, then workflows are published in a `SmartInitializingSingleton`, so before the web server, the outbox relay and DBOS start, under the `StartLock`: of replicas that start together one publishes, and the next one compares. With a wrong agent or workflow definition the process does not start.
- An attempt limit, retry delay, retention or cleanup interval under `asf.outbox` that is not above zero also stops the start.
- The cleanup runs at a fixed rate, so on a thread of its own: with a fixed delay it would hold up the relay.
- `ASF_WORK_ITEM_BUDGET_USD` and `ASF_RUN_BUDGET_USD` set the default budgets; with one that is not above zero the process does not start.
- `asf.review-workflow` (`ASF_REVIEW_WORKFLOW`) and `asf.tests-workflow` (`ASF_TESTS_WORKFLOW`) name the workflows for reviews and for requests for tests; without a file the process starts and says so. `ReviewRequested` is handled outside any workflow (`ImportPullRequestCommand`).

## Dependencies

- Uses: `asf-project-workflow-adapter-api`, `asf-project-workflow-persistence`, `asf-project-workflow-rest-api`, `asf-work-management-adapter-api`, `asf-agent-execution-adapter-api`, `asf-work-management-persistence`, `asf-work-management-rest-api`, `asf-agent-execution-persistence`, `asf-agent-execution-rest-api`, `asf-execution-client`, `asf-knowledge-persistence`, `asf-knowledge-adapter-api`, `asf-governance-persistence`, `asf-governance-rest-api`, `asf-governance-adapter-api`, `asf-change-delivery-persistence`, `asf-change-delivery-rest-api`, `asf-change-delivery-adapter-api`, `asf-change-delivery-adapter-github`, `asf-channels-core`, `asf-channels-persistence`, `asf-channels-adapter-slack`, `asf-orchestrator-dbos`, `asf-orchestrator-rest-api`, `asf-platform-messaging-rest-api`, `asf-platform-security`, `asf-platform-web`, `asf-platform-portal`, `asf-platform-observability`, `asf-agent-execution-client` (test), `asf-governance-client` (test)
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-control-plane-runtime -am` (`FirstSliceTest`: the test plays the agent worker over HTTP, with the agents from before specifications; `SpecificationSliceTest`: the same for a workflow that begins with a specification; `WorkflowFilesTest`; `ShippedWorkflowsWalkTest`: the shipped versions pass the check of drafts; `RecentWorkPersistenceTest`: what the comparison of a draft with recent work reads; `AgentFilesTest`, which also reads the example of the README and the price list; `AgentPinMigrationTest`; `SuiteFilesTest`, which also reads `deploy/compose.yaml`; `ArtifactTypePublicationTest`, `AgentProducesTest`, `ArtifactTypeFilesTest`, `ArtifactPersistenceTest` and `ArtifactMigrationTest`; `ProjectPersistenceTest`: what the database promises about projects and drafts; `WorkFactsPersistenceTest`: what figures read of the journal, the gates and the pull requests; `SeparationTest`; `PolicyFilesTest`; `PolicyPublicationTest`: publishing, the first activation and what the database refuses; `WorkflowPublicationTest`, `AgentPublicationTest`, `OutboxSettingsTest` and `IdentityTest`: starts that must fail; `ReplicationTest`: two contexts that start at once on an empty database, workflows that are taken over and given up with the real DBOS, and the executor ID; `PullRequestPollerTest`: the lease; `ApiUsersTest`; `DeliverySettingsTest`: starts that must fail, and a start without the App; `DeliveryTargetsTest`: the checks of a repository; `OlderReleasesTest`: reading what processes of an older release send; all but the last with PostgreSQL in Testcontainers). `PublishedVersionPersistenceTest`: what it promises about versions that people publish. `AgentFiguresPersistenceTest`: when runs end, and which runs and work items the figures of versions and the comparison of canaries rest on. `CanaryPersistenceTest`: what the database promises about canaries and what their figures count.

`ChannelsSettingsTest`: starts that must fail; `ChannelsPersistenceTest`: repeated and simultaneous events, and the lease.

`PortalTest`: starts with and without the portal and with other users. `PortalExamplesTest`: the examples of `portal/src/api/examples` have the fields of the answers.

- Quality runs here: `QualityConfiguration` wires the checks, `VerificationSweep` runs verifications on threads of its own (`asf.verification.*`), `QualityFile` reads `config/quality.yaml` and `CoverageSettings` the `coverage` of the repositories.

## Builds

`BuildWatchPoller` looks at watched branches, on one replica at a time (lease `watched-branches`); `PullRequestPoller` also prepares repeated diagnoses again and forgets old failures. A user named `factory` stops the start while a branch is watched.
