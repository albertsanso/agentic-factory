# AGENTS.md

This file provides guidance to coding agents when working with code in this repository. Add guidance here: [CLAUDE.md](CLAUDE.md) only imports this file.

First slice of an agentic software factory: an intent goes through an outbox and durable DBOS workflows to an Analyst agent, whose specification the requester approves, and then to a Coder and a Tester agent, which change a Git repository inside a sandbox. The result is a patch, and for a repository on GitHub also a pull request. Java 25, Maven multi-module, Spring Boot 4, PostgreSQL. [README.md](README.md) says how to run the processes and lists their environment variables.

## Build and test

`JAVA_HOME` must point to JDK 25; a non-interactive shell may not have it set (look under `~/.jdks`). `commons-core` and the in-memory buses (`org.albertsanso`, snapshots) must be in the local Maven repository; see [README.md](README.md). Tests need Docker or Podman. With rootless Podman, run its service without an idle timeout: `podman.socket` stops it after 5 idle seconds, and Testcontainers then fails with "Broken pipe" on its next call after a long test.

```bash
systemctl --user stop podman.socket podman.service
podman system service --time=0 &
export DOCKER_HOST=unix://$XDG_RUNTIME_DIR/podman/podman.sock TESTCONTAINERS_RYUK_DISABLED=true
```

```bash
scripts/verify.sh all            # what CI runs for a change, its parts side by side: the fastest full run
scripts/verify.sh isolation      # the sandbox tests with gVisor; "all" leaves it out where gVisor is missing
scripts/verify.sh cluster        # sandboxes on a kind cluster that it makes; "all" leaves it out where it cannot
scripts/verify.sh DeliveryIT     # one part: modules, DeliveryIT, ContainmentIT, other-e2e or portal
scripts/verify.sh other-e2e-1of3 # one shard of a part with end-to-end tests, as a job of CI runs it
scripts/verify.sh all RecoveryIT # then RecoveryIT, which runs alone, as UpgradeIT does
```

`scripts/verify.sh` is the only definition of the parts: `build.yml` takes its list of jobs from `verify.sh --list` and runs one part, or one shard of a long part (`ci_shards` in the script), in each. With Podman it starts a service of its own, whatever `DOCKER_HOST` says, whose containers log to files (journald drops messages under load) and, where there is a tmpfs, live in a store in memory that reads the images of the usual one. That store is several times as fast with many containers, and is removed with what is left in it when the script ends; `podman ps` without its configuration does not show these containers. `all` needs bash 5.1. It goes further than CI: it builds once, then runs `modules` (with `-T 2`) and shards of the parts with end-to-end tests side by side, each in its own copy of the build, `target/verify/<shard>`, with its logs and reports, and its output in `target/verify/<shard>.log`. A shard is a share of the test methods (`-Dasf.shard=2/5`, `ShardFilter` in `asf-e2e-tests`), and the number of shards per part is in the script. Each shard has its own ports (`ASF_E2E_PORTS`). It runs one shard for every 3 GB of free memory, at most one for every two processors; `ASF_VERIFY_JOBS` sets the number. The shards share the container engine, so a test must count, inspect and remove only containers of its own (`Factory.sandboxes` in the end-to-end tests), and a test method must not depend on another one of its class. Runs of the script on one machine lock each other so that `RecoveryIT` and `UpgradeIT` are alone; `./mvnw` run directly does not, and `RecoveryIT` removes every sandbox created after it started.

Maven itself runs everything in one process:

```bash
./mvnw verify                 # everything: unit tests (*Test) and integration tests (*IT)
./mvnw verify -DskipITs       # without the integration tests, which take most of the time
./mvnw clean verify -Precovery   # adds RecoveryIT, which kills and freezes processes
```

Pass `-am` when building one module. Without it Maven cannot resolve the sibling modules, or silently takes old ones from the local repository:

```bash
# the architecture rules, over all modules
./mvnw clean test -pl asf-architecture-tests -am
# one unit test class
./mvnw test -pl asf-tool-gateway/asf-tool-gateway-core -am -Dtest=ToolGatewayTest -Dsurefire.failIfNoSpecifiedTests=false
# one integration test method
./mvnw clean verify -pl asf-e2e-tests -am '-Dit.test=DeliveryIT#agentsDeliverAnIntent' -Dfailsafe.failIfNoSpecifiedTests=false
# one deployable jar
./mvnw package -pl asf-execution/asf-execution-runtime -am -DskipTests
```

- `-DskipTests` does not skip the integration tests of every module: to build without running any test, use `-Dmaven.test.skip.exec=true`.
- Use `clean` with `-Dit.test`: otherwise a failure report left in `target/` by an earlier run can fail a module that runs no test this time.
- `-Dit.test` overrides the profile exclusions. Never select `SmokeIT` or `CompactionSmokeIT` or use `-Psmoke` without being asked: those tests call the real, billed Claude API. All other tests use `FakeClaude`.
- `ASF_CONTAINER_CLI=docker|podman` forces the container tool in `SandboxIT` and `DeliveryIT`. Without it, `docker` wins if installed.
- The end-to-end tests run the five jars through `Factory`; each process logs to `asf-e2e-tests/target/<module>.log`.
- CI (`build.yml`) runs the parts of `scripts/verify.sh` in parallel jobs: `ContainmentIT` and `DeliveryIT` have one each, every other end-to-end test runs in `other-e2e` without being listed, split over three jobs (`other-e2e-1of3`), and `modules` runs the rest. `isolation` needs gVisor (`scripts/install-runsc.sh`) and runs `SandboxIT`, `SandboxEgressIT`, `SandboxPreviewIT` and `ContainmentIT` with isolated sandboxes. `cluster` needs `kind` 0.33.0, `kubectl` and, with Docker, no swap, makes the cluster of `scripts/cluster.sh`, checks its nodes with `deploy/kubernetes/check.sh` and runs the sandbox tests of the Kubernetes adapter and `ClusterIT` there (Maven profile `cluster`); with rootless Podman the cluster applies no limits of pods, so the tests of limits run only in CI. `portal` is the only part that needs Node: it checks, tests and builds [portal](portal/AGENTS.md) and then runs `PortalIT` in a browser (Maven profile `portal`; without it `PortalIT` is not even compiled). The job `verify`, which `main` requires, passes only if all of them do.
- There is no linter for Java. The static checks are a Maven Enforcer rule that bans frameworks from `api`, `core` and kernel modules, and the ArchUnit rules of `asf-architecture-tests` on packages and access. Building one module does not run the rules; `./mvnw test`, and so `verify`, does.

## Architecture

Code is split by bounded context (`asf-work-management`, `asf-agent-execution`, ...) and inside each by role: `-api` (contract records and interfaces), `-core` (logic, plain Java), `-persistence`, `-rest-api`, `-client` (HTTP implementation of `-api`), `-adapter-api` (in-process implementation of `-api`), other `-adapter-*`, `-runtime` (Spring Boot process).

- `api` depends only on `asf-platform-kernel`. `core` may use other contexts' `api`, never their `core`. Only runtimes choose between an in-process implementation and a `client`.
- Aggregates (`WorkItem`, `Run`) extend `Entity` from `commons-core` and follow the `java-ddd-toolkit` skill, with these differences: no event bus, accessors without `get`, and published events stay records in `api`. Aggregates record library events; the `-persistence` adapter translates them and appends them to the outbox.
- `-core` is the domain and does not depend on its own `-api`. Inbound adapters (`-rest-api`, `-adapter-api`, `-mcp-server`, `-dbos`, the worker loop) reach it only by pushing commands and queries to `CommandBus` and `QueryBus`, and translate between its types and `-api`; see the access rule in the `java-ddd-toolkit` skill. A bus answers them with read models, never with an aggregate, and a `-client` uses no `core`.
- `domain` does not use `application`, nor does the root package of a `core`, and use cases do not use each other. A `core` uses another context only through its `api` (and the kernel).
- In a `-core` module every command or query and its handler live in `dev.asf.<context>.core.application.<use case>`, one subpackage per pair, named after the message without its suffix (`application.submitintent`). Entities and value objects, with their enums and sealed types, live in `dev.asf.<context>.core.domain.model`, domain events in `dev.asf.<context>.core.domain.event`, and outbound ports (interfaces that an adapter implements) in `dev.asf.<context>.core.domain.port`. Domain services, exceptions and read models stay in `dev.asf.<context>.core`.
- Each runtime registers the handlers of its process by hand. A command or query must be handled in the process that pushes it.
- JPA entities (`*JPA`) exist only in `-persistence`, separate from the aggregates. There, everything that stores one domain entity (JPA entity, mappers, Spring Data helper, repository implementation) is in `dev.asf.<context>.persistence.<entity>`, such as `persistence.workitem`. The outbox itself is plain JDBC. No class is directly in the base package of a `-persistence` module, and no other module has JPA entities; `@Embeddable` keys need no suffix.
- `core` classes are not Spring components. Runtimes wire them by hand, for the control plane in `BusConfiguration`, `ContextConfiguration`, `OrchestratorConfiguration` and `PlatformConfiguration`.

Every call between processes and to the public API is authenticated: processes sign short-lived tokens with their own keys (`asf-platform-security`), API users have tokens from a file, people sign in to the web portal with a password and get a session with the same rights (`asf-platform-portal`), and each receiving runtime except the tool gateway lists in its `SecurityConfiguration` who may do what (`asf-platform-web`), denying the rest. The tool gateway checks the run token only. A new endpoint needs a rule there. `scripts/identities.sh` creates the keys and users.

Processes are separated by trust level:

| Runtime | Only one that |
| --- | --- |
| `asf-control-plane-runtime` | holds state (database), the API users and the GitHub App key; serves the web portal; hosts work management, run records, budgets, quality, change delivery and the orchestrator |
| `asf-llm-gateway-runtime` | has model credentials |
| `asf-tool-gateway-runtime` | gives agents their tools (MCP), checked per run; keeps no state; has the credentials of external tool servers |
| `asf-execution-runtime` | creates sandboxes |
| `asf-agent-worker-runtime` | runs the agent loop; no database access, claims runs over HTTP |

## Module index

Before you change a module, read its `AGENTS.md`, and its parent's. Claude Code does not load them by itself here, because the root has a `CLAUDE.md`. When a module's responsibility, key types or rules change, or you add a module, update its `AGENTS.md` and the line that describes it in the parent file (for a top-level module, in the table below) in the same change.

| Module | Responsibility |
| --- | --- |
| [asf-platform](asf-platform/AGENTS.md) | Kernel types; outbox and event delivery; identities and access rules; sessions of the web portal; observability |
| [asf-project-workflow](asf-project-workflow/AGENTS.md) | Workflow definitions and their published versions; projects: their settings, who has access to them, and their setup |
| [asf-work-management](asf-work-management/AGENTS.md) | Intents, work items and their lifecycle; the tasks of a plan and their progress; requirements, the backlog and iterations of projects; the overview of open work and the figures of delivery |
| [asf-agent-execution](asf-agent-execution/AGENTS.md) | Agent versions, from folders and from people, how they do and which work item uses which; the released version of each role, and canaries of others; runs: queue, leases, tokens, collected changes, model usage and cost, tool calls, transcripts, their traces and replays; merging the changes of tasks |
| [asf-knowledge](asf-knowledge/AGENTS.md) | Artifacts: the versioned reports and change sets that runs produce, and the schemas of their types |
| [asf-governance](asf-governance/AGENTS.md) | Cost budgets of work items and runs; versions of the policy about changes, and the risk tiers and approvals that follow from the active one; gates and their decisions; the audit journal and the provenance of changes |
| [asf-quality](asf-quality/AGENTS.md) | Verification of the exit criteria of stages: findings, the checks that the factory runs itself, accepted findings; evaluations of agent versions with suites of golden tasks |
| [asf-change-delivery](asf-change-delivery/AGENTS.md) | Pushing an approved change to a branch and opening a pull request; reviews of pull requests that people wrote |
| [asf-preview](asf-preview/AGENTS.md) | Temporary, running instances of a change that people start and open |
| [asf-orchestrator](asf-orchestrator/AGENTS.md) | Stage transitions as durable workflows |
| [asf-llm-gateway](asf-llm-gateway/AGENTS.md) | The only route to Claude |
| [asf-tool-gateway](asf-tool-gateway/AGENTS.md) | The catalogue of tools and the external tool servers; agent tools over MCP: checked against the agent version of the run, limited, recorded, output marked untrusted |
| [asf-execution](asf-execution/AGENTS.md) | Sandboxes, on this machine or on a Kubernetes cluster |
| [asf-agent-worker](asf-agent-worker/AGENTS.md) | The agent loop |
| [asf-control-plane-runtime](asf-control-plane-runtime/AGENTS.md) | Process with all state and the orchestrator |
| [asf-e2e-tests](asf-e2e-tests/AGENTS.md) | End-to-end tests of the five processes |
| [asf-architecture-tests](asf-architecture-tests/AGENTS.md) | ArchUnit rules on packages and access, over the classes of every module |
| [portal](portal/AGENTS.md) | The web portal, an npm project outside the Maven build |
| [deploy](deploy/AGENTS.md) | Images, Compose description and upgrade script for a single host |

### One transition per event

State changes append a `DomainEvent` to the outbox in the same transaction. `OutboxRelay` delivers it to a `Subscription`, and `WorkflowStarter` starts a short `DeliveryWorkflow` whose ID is the event ID. It performs one transition chosen by `WorkflowInterpreter` (engine-free, in `asf-orchestrator-core`) and ends; nothing waits inside a workflow. So:

- Delivery is at least once and unordered, and steps can repeat: handlers and commands must be idempotent.
- An event whose delivery fails is retried with growing delays and set aside after 20 attempts, until an operator replays it. Delivered events are removed after a retention period, so do not rely on the outbox for history.
- Events are matched by simple class name, so renaming an event record strands pending ones.
- Change `dbos.application.version` only when the steps of a workflow change.
- The policy about changes is `config/policies/<version>/` (`policy.yaml` with the rules of the risk tiers, the lowest tier of each approver role and the risk classes of projects, `tests.yaml` with examples). The control plane publishes new versions at startup, after checking their examples and the mandatory rules (code, `MandatoryRules`), and only a person with the approver role `security` activates one; the first start activates the highest. Each assessment follows the version that is active then and stores it with the required roles. After the last stage of a workflow that results in a change, the interpreter opens a gate for these roles besides those of the definition, so a definition can add approvals and never remove one. Without a decision of the policy the work item is blocked.
- A repository belongs to one *project* at most, set up over HTTP (`asf-project-workflow`), and otherwise to the default project, a rule without a row that works as the factory does without projects. A work item keeps the project of its submission. `ProjectSeparation` answers everything below `/work-items/{id}` and `/gates/{id}` for those without access as if it did not exist; lists filter by themselves, and `SeparationTest` fails for an operation that nobody thought about. A project chooses a workflow version and a risk class of the active policy (`risk-classes` in `policy.yaml`), assigns the approver roles that count in it, and can add approvals and budgets; it cannot take an approval away. Operators and auditors see every project.
- A project may have *requirements*, versioned, with criteria whose IDs the specification of each work item must keep; an epic groups others and gets no work. A version is split into *slices*, and `RequirementWorkStarter` creates the work item of each, with an ID made from its name, once those that it waits for are done. The status of a requirement is computed from work items and the coverage that Testers reported, never stored. In continuous flow people start a requirement; in a timeboxed *iteration* its slices start with the approved scope. All planning of a project is serialised by a lock on `work_management.project_planning`. A scope and a change of it are approved by digest, and not by gates; `GET /scope-approvals` lists them. `ImpactAnalysis` and `ScopeSelection` are pure and computed by the factory; the Iteration Planner, a run without a work item, tools or sandbox (`RunApi.requestProposal`, `ProposalEnded`), only judges what serves the goal and splits. An active iteration keeps its workflow version, and the project cannot change version or mode meanwhile. `IterationSweep` ends one whose time is over.
- Workflow definitions are files in `config/workflows`, one per version. The control plane publishes them at startup; a published version never changes, and a work item keeps the one it started with. A `description` in the file is for people and not published. `standard@1.0.0` has the stages of `simple@2.0.0` and asks people one tier earlier, for projects that choose it; `1.1.0` adds who approves the scope of iterations. The shipped `simple@2.0.0` is `specify` by `analyst` (it writes a specification, or blocks with its questions, and its changes are discarded) with a gate that only the requester of the work decides, at every tier, then `implement` by `coder`, `test` by `tester` with the checks of the factory (secrets, unsafe code, dependencies, weakened tests), `review` by `reviewer` and `security` by `security`, whose changes are discarded, with a gate after `security`: from tier 2 a change waits for approval. Defects and unmet exit criteria return to `implement` for at most 3 rounds in all. A stage with `exit` criteria is verified before its gate: the workflow asks `asf-quality` and ends, `VerificationSweep` runs the checks outside any workflow, and `StageVerified` starts the next one. A check that cannot run blocks the work item and is never passed. Every run after `specify` gets the approved specification with its instructions, and the Tester says which tests cover each criterion: a claim that gates and pull requests show and that holds nothing. The requester never decides about the change: a gate is about a specification only if its run stored one. `simple@1.2.0` (no specification), `1.1.0` (no checks) and `1.0.0` (no gate, so only the policy asks) stay for the work that started with them. `planned@1.0.0`, which only a project or `ASF_WORKFLOW` chooses, puts `plan` by `planner` before `implement`, whose `tasks` setting makes it carry out the tasks of the plan, at most `max-parallel` at a time: the work item waits for one *pass* through the stage, which has the ID of a run and is none, while the `TaskPlan` of work management waits for the runs and merges of the tasks. Each finished task is merged into the one `change-set` of the work item, one at a time (`TaskMerge`, `MergeSweep`), and an agent resolves a conflict; until then its change is a `task-change-set` that nobody else reads. Once all are merged, the stage is an ordinary one with one Coder, for defects and feedback; nothing returns to the plan. `review@1.0.0` is the workflow of reviews (`ASF_REVIEW_WORKFLOW`), with the roles `pull-request-reviewer` and `pull-request-security`. A gate waits like a run does: the workflow opens it and ends, and the decision is an event that starts the next one. So does delivery: for a repository with `github` in `config/repositories.yaml`, the work item is `DELIVERING` after the last stage and gate, and the control plane pushes the change and opens the pull request outside any workflow (`asf-change-delivery`); the events `PullRequestOpened` and `DeliveryFailed` start the workflows that put the work item `IN_REVIEW` or block it. It is `DONE` only when people merge the pull request and `CANCELLED` when they close it. The control plane polls GitHub for each open pull request (no webhook, nothing is exposed to GitHub): a failed check, a review that requests changes or a conflict becomes the event `PullRequestFeedback`, which sends the work item back to the stage that its workflow names with `feedback-to` (`implement` in the shipped one, otherwise the first stage), with the stages and gates after it, as a rework round (checks, until the rounds are used up) or not (a review resets them, a conflict counts none). A round starts from what the branch holds, people's commits included, and adds commits on top of it; nothing forces a push after the pull request opened. Those who committed to the branch do not approve its gate. Other repositories end `DONE` at once. A work item can also be the review of a pull request that a person wrote (`POST /pull-request-reviews`, workflow `review` with `result: review`): the request records `ReviewRequested`, change delivery imports the head outside any workflow and records `PullRequestImported`, which starts the first stage, findings lead on like a success and never return work, and after the last stage the same `DeliveryRequested` makes change delivery post one comment review (`PullRequestReview`) and record `ReviewPosted`, which completes the work item. Nothing in a review pushes, approves or merges. A request for tests (`POST /test-generations`, workflow `tests`, `ASF_TESTS_WORKFLOW`) is an intent that the factory writes: `test-writer` writes, `test-reviewer` judges without changing, and the criteria `test-only` and `coverage-gain` are checked by the factory and are never findings, so nobody can accept them; defects are findings of a successful run, readable at `GET /work-items/{id}/reports`.

### Overview and figures

`GET /overview` and `GET /delivery-figures` are computed on request, in work management, from its own rows and one lookup in each other context; there is no read model. When work ended or was blocked comes from the audit journal (`WorkHistory`). `DeliveryFigures` alone decides what a figure counts, for the figure and for the list behind it. A merge is recorded first, and then whether people committed to the branch; what stays unknown is left out and counted, never taken for accepted. The dashboard of the portal shows both.

### Runs and sandboxes

A worker claims a run and renews its lease; after three lost attempts the run fails. Each attempt gets its own run token and its own sandbox, a container of the machine or a pod of a cluster (`ASF_SANDBOX_PLATFORM`), which has a kernel of its own from gVisor and is checked for that before the repository enters it (`ASF_SANDBOX_ISOLATION=shared-kernel` turns it off for development; the tests share the kernel unless `ASF_SANDBOX_RUNTIME` is set). The factory's own scans run in sandboxes of the scanner image, which only the control plane can start. When a run succeeds or reports defects, the control plane collects the diff from the sandbox itself, not from the agent's report, and the next stage starts from a fresh sandbox with that diff applied. Sandboxes have no network and no credentials, and remove themselves when their lifetime ends.

Besides the built-in tools (`ToolCatalogue`), the tool gateway offers the tools of the external MCP servers in `config/tool-servers.yaml`, named `<server>__<tool>` (`ExternalToolName`); only tools that read. The gateway looks at each server every minute and reports what it shows; agent execution keeps the registry (`ExternalTool`), where a security approver approves a definition by its digest (`ToolDigest` in the kernel, which both sides compute) and a changed one is withheld. The grant of each run says which are offered (`ExternalToolOffers`), and the gateway checks the server's digest again before a call that rests on a look older than a minute. Calls to external tools keep the placeholders of redacted secrets, and their credentials are read by the tool gateway alone.

The tool gateway runs a tool only after the control plane has admitted the call (`ToolCallLedger`), which counts it against the limit of the agent version, answers a repeated call ID from the first call and records it without content (`ToolInvoked`).

A run trace (`GET /runs/{id}/trace`, `RunTrace`, pure) is computed from what is stored about a run; there is no table of steps. It holds no content and is not recorded, so it can be polled. The content of a step and the export (`/trace/export`, format `asf-run-trace/1`) are reads of the transcript, recorded before anything is returned. Only operators and auditors may read either. A **replay** (`RunPurpose.REPLAY`, operators only) repeats an ended run of a work item: its own ID stands for a work item, as for a trial, it has no pin, and it ends with `ReplayEnded`, so that nothing about the work item, canaries or figures sees it. It starts where the repeated run started (`ReplayStart`), gets that run's earlier reports and the run budget of its work item. One rule, `Replayability`, says whether a run can be replayed.

Agents are configuration, not code, and versioned: `config/agents/<role>/<version>/` holds `agent.yaml` (model, effort, tools, limit, rules) and `prompt.md`. Only the control plane reads them; it publishes new versions at startup and hands the worker, the tool gateway and the LLM gateway their part of the version of each run. A published version never changes, new work uses the released one, which only a person changes (the first publication of a role releases its highest version), and a work item keeps the version of each role that its first run of that role got. Repositories that intents may name are listed in `config/repositories.yaml`.

An operator can also publish a version without a folder, based on a published one (`PublishAgentVersionCommand`): prompt, model, effort, tools and limits can change, and everything else comes from the base. Its number has a last part of 1000 or more, which new folders must not use, and it is only in the database. If no single approved version of the role has all of its tools, no run gets it until another operator approved it (`PublishedVersion.whyNotUsable`, which whatever gives work to a version must ask).

A *canary* (`AgentCanary`, started by an operator) gives a version the new work of the repositories that it names, before its release. `CanarySweep` ends it when too much of its work was blocked, its runs failed or cost too much; only what the agent answers for counts, which `AgentCanaries.figures` alone decides. People release or withdraw it. `CanaryComparison` shows it next to the version that it would replace, on ended work in the same repositories, and names no winner; what was accepted is decided by `DeliveryFigures` (`WorkOutcomes`).

Suites of golden tasks (`config/suites/<role>/<suite>/<version>/`, published like agents, read by the control plane alone) evaluate agent versions on request. A *trial* is one run without a work item (`RunApi.requestTrial`), which ends with `TrialEnded` in place of the events that start workflows, so the orchestrator is not involved. `EvaluationSweep` requests trials, grades each ended one with a hidden test in a fresh sandbox and ends evaluations. A role that has a suite can only release a version that passed against the released one (`AgentEvaluations`); the verdict is computed from the stored trials, never stored.

Each context owns a database schema with its own Flyway history under `db/migration/<schema>`. A new schema must also be added to the list in `PlatformConfiguration`.

## Planning and documentation

- Work is planned with OpenSpec: `openspec/specs/` is current behaviour, `openspec/changes/<name>/` a planned change (`openspec list`). Tasks marked **(owner)** need the project owner.
- [openspec/ROADMAP.md](openspec/ROADMAP.md) orders the active changes by phase and dependency. It is generated: run `python3 openspec/roadmap.py` after you add or archive a change, or edit its **Roadmap phase** or **Depends on** line.
- [docs/requirements/project-structure-and-modules.md](docs/requirements/project-structure-and-modules.md) describes the target structure, most of which does not exist yet. Its "First slice" section says what is implemented and what is still simplified.
- [docs/requirements/initial/](docs/requirements/initial/technical-overview.md) holds the original technical overview and UI mockups.
