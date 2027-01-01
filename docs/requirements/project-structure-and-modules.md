# Agentic software factory: project structure and modules

Dec 12, 2026 · Proposal, based on the [technical overview](initial/technical-overview.md)

## Summary

This document proposes a Maven multi-module structure on Java 25 for the factory described in the technical overview. The code is split twice:

1. **By function.** Each main project is one functional boundary: the seven bounded contexts of the domain model, plus the orchestrator, the agent worker, the two gateways, the execution plane and the channels.
2. **By implementation role.** Inside each main project, submodules separate the contract (`api`), the business logic (`core`), the technical adapters (`rest-api`, `persistence`, `adapter-*`) and the deployable process (`runtime`).

The complete structure has 18 top-level entries and 81 leaf modules, packaged into **six deployable processes**. Phase 1 of the roadmap needs 53 of those modules. A first slice of 87 modules is already implemented in this repository; see [First slice](#first-slice).

Three decisions shape everything else:

- **A context is a module boundary, not a service.** The control plane contexts share one process. A process of its own is reserved for code that needs a different trust level or scales differently.
- **`core` has no framework dependencies.** Spring, DBOS, JDBC and vendor SDKs appear only in adapters and runtimes.
- **Contexts depend on each other only through `api` modules.** The same interface can be served in-process or over HTTP, so a context can move to its own process without changes to its callers.

### Assumptions

The overview leaves some technology choices open. This proposal assumes the following; only the modules in the last column change if you choose differently.

| Concern | Assumed choice | Modules affected |
| --- | --- | --- |
| Application framework | Spring Boot 4 | `*-rest-api`, `*-persistence`, `*-client`, `*-runtime`, `asf-platform` |
| Durable workflow engine | DBOS Transact, a library that stores workflow state in PostgreSQL (decided) | `asf-orchestrator-dbos` |
| Database | PostgreSQL with one schema per project, pgvector for embeddings | `*-persistence` |
| Event log | PostgreSQL with transactional outbox; Kafka possible later | `asf-platform-messaging` |
| Policy engine | Built-in path rules behind the port `PolicyEngine`; a policy language can follow when a rule needs it | `asf-governance-core` |
| Maven `groupId` and base package | `dev.asf` (placeholder) | All |

## Main projects: functional boundaries

The overview gives two views of the system: seven bounded contexts (what the factory knows) and six planes (where things run). The main projects come from combining them. Each bounded context becomes a project. A component of the architecture that owns no domain concept, but has its own trust boundary or engine, also becomes a project.

```mermaid
flowchart TB
    subgraph CP["Control plane · one process"]
        direction TB
        OR["<b>orchestrator</b><br/><small>coordinates the contexts</small>"]
        subgraph CTX["Bounded contexts"]
            direction LR
            PW["project-workflow"] ~~~ WM["work-management"] ~~~ AE["agent-execution"] ~~~ GOV["governance"] ~~~ CD["change-delivery"] ~~~ QE["quality"]
        end
        CH["channels"]
        OR --> CTX
        CH --> CTX
    end
    AW["<b>agent-worker</b>"]
    LG["<b>llm-gateway</b>"]
    TG["<b>tool-gateway</b>"]
    KN["<b>knowledge</b>"]
    EX["<b>execution</b>"]
    AW -->|claims runs, returns results| AE
    OR -->|builds, previews| EX
    AE -->|collects changes| EX
    OR -->|stores artifacts| KN
    AW --> LG
    AW --> TG
    AW -->|context packs| KN
    TG -->|shell, files, tests| EX
    LG -->|records usage| AE
    LG -.->|budget check| GOV
    TG -.->|policy check| GOV
    TG -->|checks run tokens| AE
    style CP fill:#E8EEFF,stroke:#1D4ED8,stroke-width:2px
```

### Bounded contexts

| Project | Responsibility | Entities owned | Domain type |
| --- | --- | --- | --- |
| `asf-project-workflow` | Projects, workflow template catalogue, validation and compilation of definitions | **Project**, **WorkflowTemplate**, WorkflowDefinition, StageDefinition, GateRule | Core |
| `asf-work-management` | Intake, requirements, iterations, work item lifecycle, traceability matrix | **Requirement**, **Iteration**, **WorkItem**, Intent, Specification, AcceptanceCriterion, Plan, Task | Core |
| `asf-agent-execution` | Agent registry and canary state; record of every run | AgentDefinition, **Run**, Step, ModelCall, ToolInvocation, ContextPack | Core |
| `asf-governance` | Policy evaluation, risk tiers, gates, approvals, budgets, audit | Policy, RiskAssessment, **Gate**, Approval, Budget, AuditEvent | Core |
| `asf-change-delivery` | Change sets, pull requests, builds, deployments, rollbacks | Repository, **ChangeSet**, PullRequest, Build, TestReport, Deployment | Supporting |
| `asf-knowledge` | Artifact store, code index, knowledge base, context packs, agent memory | **Artifact**, KnowledgeItem, CodeIndexEntry, Memory | Supporting |
| `asf-quality` | Eval suites and scoring; review and security findings | **EvalSuite**, EvalCase, EvalResult, Finding | Supporting |

Aggregate roots are in bold, as in the overview.

### Platform capabilities

| Project | Responsibility | Why it is a separate project |
| --- | --- | --- |
| `asf-orchestrator` | Runs delivery, heal, campaign, incident, iteration and eval workflows | Coordinates all contexts and owns none of their state |
| `asf-agent-worker` | The agent loop: plan, act, observe, reflect; output validation and repair | Probabilistic code; must not share a process with authoritative state |
| `asf-llm-gateway` | Single egress to models: routing, redaction, caching, metering | Holds the model provider credentials |
| `asf-tool-gateway` | MCP endpoint for agents: scopes, argument validation, rate limits, audit | Enforces policy on every tool call |
| `asf-execution` | Sandboxes, build and test runners, preview environments | Needs privileges on the container platform that nothing else should hold |
| `asf-channels` | Notifications, and ChatOps commands and approvals | Serves several contexts, so it belongs to none |

### Shared and assembly

| Entry | Responsibility |
| --- | --- |
| `asf-platform` | Shared kernel and technical libraries: messaging, web, observability, security |
| `asf-control-plane-runtime` | Single module that packages the control plane contexts and the orchestrator as one process |
| `asf-e2e-tests` | Single module with the nightly end-to-end run against a demo repository |
| `asf-architecture-tests` | Single module with the ArchUnit rules over all other modules |

The web portal and the IDE plugin are not Maven modules. They are separate clients of the REST APIs, with their own toolchains. The portal is the npm project `portal/`; the control plane serves its files and holds its sign-in (`asf-platform-portal`).

## Submodules: implementation roles

Every project uses the same vocabulary, so a module's name tells you what it may contain. A project only has the submodules it needs.

| Submodule | Contains | Must not contain |
| --- | --- | --- |
| `<project>-api` | Published contract: the interfaces other projects call, domain events, DTOs as records | Business logic, framework annotations, anything of `core` |
| `<project>-core` | Domain model, commands and queries with their handlers, outbound ports such as `SourceControl` or `Sandbox` | Spring, DBOS, JDBC, HTTP, vendor SDKs |
| `<project>-persistence` | Repository implementations and Flyway migrations for the project's own schema; outbox writes in the same transaction | Access to another project's tables |
| `<project>-rest-api` | Controllers, inbound webhooks, OpenAPI description | Business rules |
| `<project>-client` | HTTP implementation of the `-api` interfaces, for callers in another process | Anything beyond transport |
| `<project>-adapter-api` | In-process implementation of the `-api` interfaces: pushes commands and queries, translates types | Business rules |
| `<project>-adapter-<tech>` | One outbound integration: GitHub, Jira, Kubernetes, a model provider | Knowledge of a second vendor |
| `<project>-runtime` | Spring Boot main class, wiring, configuration, container image | Logic of any kind |

Three rules keep this from getting out of hand:

- **A `runtime` module is a process.** Contexts that share a process share a runtime, so most contexts have no runtime of their own. Extracting one later means adding its `-runtime` and `-client` modules.
- **An `adapter-api` module exists only when another context in the same process calls the interface.** Today that applies to project-workflow, work-management and agent-execution. Other contexts get one when their first caller appears; the module counts here do not include those.
- **A `client` module exists only when a caller lives in another process.** Today that applies to agent-execution, governance, knowledge, the LLM gateway and execution.

Event handlers need no module type. A handler is a use case in `core`; the runtime subscribes it to the event log through `asf-platform-messaging`.

### Example: how one project looks inside

```
asf-governance/
  asf-governance-api/           dev.asf.governance.api
    BudgetGuard, PolicyApi, GateApi, GateRequested, GateDecided, BudgetExceeded
  asf-governance-core/          dev.asf.governance.core
    domain/                     Gate, Approval, Policy, RiskAssessment, Budget, AuditEvent
    application/                EvaluateGate, DecideGate, AssessRisk, CheckBudget, SetBudget, FindBudget
    port/                       GateRepository, BudgetRepository, PolicyEngine, AuditLog
  asf-governance-persistence/   dev.asf.governance.persistence
  asf-governance-rest-api/      dev.asf.governance.rest
  asf-governance-client/        dev.asf.governance.client
```

## Complete module tree

The number in brackets is the roadmap phase in which the module first appears. Modules without a number belong to phase 1.

```
asf/
  pom.xml                                       # parent and aggregator
  asf-platform/
    asf-platform-kernel/                        # typed IDs, RiskTier, Money, event envelope
    asf-platform-messaging/                     # outbox, event log, subscriptions
    asf-platform-web/                           # errors, authentication, idempotency headers
    asf-platform-observability/                 # OpenTelemetry, trace propagation
    asf-platform-github/                        # [3] the GitHub App and calls to GitHub, for its adapters
    asf-platform-portal/                        # Sign-in of the web portal and serving of its files
    asf-platform-security/                      # run tokens, workload identity, vault access

  asf-project-workflow/
    asf-project-workflow-api/
    asf-project-workflow-adapter-api/           # in-process Workflows
    asf-project-workflow-core/                  # template inheritance, validation, compiler
    asf-project-workflow-persistence/           # published definitions
    asf-project-workflow-rest-api/              # [3]
  asf-work-management/
    asf-work-management-api/
    asf-work-management-adapter-api/            # in-process WorkItemApi
    asf-work-management-core/                   # packages: intake, requirement, iteration, workitem
    asf-work-management-persistence/
    asf-work-management-rest-api/
    asf-work-management-adapter-classifier/     # [3] intent classification through the LLM gateway
  asf-agent-execution/
    asf-agent-execution-api/
    asf-agent-execution-adapter-api/            # in-process RunApi
    asf-agent-execution-core/                   # packages: registry, run
    asf-agent-execution-persistence/
    asf-agent-execution-rest-api/               # workers claim runs and return results here
    asf-agent-execution-client/
  asf-governance/
    asf-governance-api/
    asf-governance-core/                        # packages: policy, risk, gate, budget, audit
    asf-governance-persistence/
    asf-governance-rest-api/
    asf-governance-client/
  asf-change-delivery/
    asf-change-delivery-api/                    # [2]
    asf-change-delivery-core/                   # [2]
    asf-change-delivery-persistence/            # [2]
    asf-change-delivery-rest-api/               # [2] includes SCM and CI webhooks
    asf-change-delivery-adapter-github/         # [2] pull requests and GitHub Actions
  asf-issue-tracking/                           # [3]
    asf-issue-tracking-core/                    # [3] work from labelled issues and what is told in them
    asf-issue-tracking-persistence/             # [3]
    asf-issue-tracking-adapter-github/          # [3] GitHub Issues; another tracker, such as Jira, is another adapter
  asf-knowledge/
    asf-knowledge-api/
    asf-knowledge-core/                         # packages: artifact, codeindex, kb, context, memory
    asf-knowledge-persistence/                  # metadata and pgvector
    asf-knowledge-rest-api/                     # [2]
    asf-knowledge-client/                       # [2]
    asf-knowledge-adapter-s3/                   # [2]
    asf-knowledge-adapter-scip/                 # [2] code index import
    asf-knowledge-runtime/                      # [2] process
  asf-quality/
    asf-quality-api/                            # [2]
    asf-quality-core/                           # [2] packages: eval, finding
    asf-quality-persistence/                    # [2]
    asf-quality-rest-api/                       # [2]

  asf-preview/
    asf-preview-api/                            # [2]
    asf-preview-core/                           # [2]
    asf-preview-persistence/                    # [2]
    asf-preview-rest-api/                       # [2]
    asf-preview-adapter-web/                    # [2] the pages of previews, on a port of their own
  asf-orchestrator/
    asf-orchestrator-core/                      # interprets compiled definitions; no engine code
    asf-orchestrator-dbos/                      # workflows, steps, starting workflows from events
  asf-agent-worker/
    asf-agent-worker-core/                      # agent loop, limits, schema validation and repair
    asf-agent-worker-adapter-mcp/               # MCP client for the tool gateway
    asf-agent-worker-runtime/                   # process
  asf-llm-gateway/
    asf-llm-gateway-api/
    asf-llm-gateway-core/                       # routing, redaction, caching, metering
    asf-llm-gateway-persistence/                # cache
    asf-llm-gateway-rest-api/
    asf-llm-gateway-client/
    asf-llm-gateway-adapter-anthropic/
    asf-llm-gateway-adapter-openai/             # [3]
    asf-llm-gateway-runtime/                    # process
  asf-tool-gateway/
    asf-tool-gateway-core/                      # scopes, validation, rate limits, untrusted tagging; no state
    asf-tool-gateway-mcp-server/                # inbound MCP; takes the place of rest-api
    asf-tool-gateway-adapter-sandbox/           # file, shell and test tools
    asf-tool-gateway-adapter-mcp/               # [2] proxies external MCP servers
    asf-tool-gateway-runtime/                   # process
  asf-execution/
    asf-execution-api/
    asf-execution-core/                         # sandboxes and applications in them; build runners are planned
    asf-execution-rest-api/
    asf-execution-client/
    asf-execution-adapter-process/              # what both adapters share
    asf-execution-adapter-docker/               # local development and phase 1
    asf-execution-adapter-kubernetes/           # [2] gVisor or Kata
    asf-execution-egress-proxy/                 # the proxy beside a sandbox
    asf-execution-runtime/                      # process
  asf-channels/
    asf-channels-core/                          # [3]
    asf-channels-persistence/                   # [3]
    asf-channels-adapter-slack/                 # [3]

  asf-control-plane-runtime/                    # process
  asf-e2e-tests/
  asf-architecture-tests/                       # ArchUnit rules over all modules

  config/                                       # not Maven: the factory's own configuration
    agents/<role>/<version>/                    # agent.yaml, prompt/, evals/
    workflows/                                  # simple, standard, regulated templates
    policies/<version>/                         # policy.yaml, tests.yaml
  deploy/                                       # not Maven: Helm charts, IaC, environments
```

**Agent roles are configuration, not modules.** The nine agents differ in prompt, model, tool scopes and evals, while the loop is the same. A prompt change therefore goes through the eval and canary path (SD-6) without a platform release. It also means the factory's agents must never have write access to `../../config`, which the overview's threat model requires.

## Dependency rules

```mermaid
flowchart LR
    RT["runtime"] --> REST["rest-api"]
    RT --> PERS["persistence"]
    RT --> AD["adapter-*"]
    RT --> OC["client of another project"]
    REST --> CORE["core"]
    REST --> API
    RT --> AA["adapter-api"]
    AA --> CORE
    AA --> API
    PERS --> API
    PERS --> CORE
    AD --> CORE
    CORE --> OAPI["api of another project"]
    OC --> OAPI
    API["api"] --> K["platform-kernel"]
    CORE --> K
    OAPI --> K
    style CORE fill:#E8EEFF,stroke:#1D4ED8,stroke-width:2px
```

1. An `api` module depends only on `asf-platform-kernel`. This makes cycles between projects impossible, even when two contexts call each other.
2. A `core` module depends on the `api` of other projects, never on their `core`, and not on its own `api`: the domain does not know its published contract.
3. Adapters (`rest-api`, `persistence`, `adapter-*`) depend on their own `core` and, to translate, on their `api`, and never on each other. Adapters that drive the domain use only its commands, queries and the values those carry, through the command and query bus. Adapters that the domain calls implement its ports.
4. Only `runtime` modules see everything, and only they choose between an in-process implementation and a `client`.
5. Each project owns its database schema. Reading another project's data goes through its `api`.

Types that several contexts need in their contracts, such as `WorkItemId`, `RunId` and `RiskTier`, live in the kernel. Without that, the governance and work management contracts would depend on each other. The kernel should stay that small: no entities and no logic shared for convenience.

### Dependencies between projects

| Module | Calls or consumes (`api`) | Reason |
| --- | --- | --- |
| `asf-project-workflow-core` | governance, quality, execution | Check the settings of a project against the policy and its risk classes (SD-7), whether the coverage of its repositories can be measured, and whether they exist |
| `asf-work-management-core` | project-workflow, execution | Pin each work item to its project and the workflow version of that; leave out the work of other projects; check that the repository of an intent exists |
| `asf-governance-core` | project-workflow, agent-execution, work-management | Read the risk class, approvals and budgets of a project; read what runs and work items cost, for budgets; find the work item of a budget |
| `asf-agent-execution-core` | quality, execution | Promote an agent version only with a passing eval (SD-6); collect the changes when a run ends |
| `asf-knowledge-core` | change-delivery | Re-index a repository after a merge |
| `asf-work-management-adapter-classifier` | llm-gateway | Classify intents |
| `asf-orchestrator-core` | project-workflow | Interpret the compiled definition |
| `asf-orchestrator-dbos` | project-workflow, work-management, agent-execution, governance, change-delivery, knowledge, quality, execution | Workflow steps call every context |
| `asf-agent-worker-core` | agent-execution, llm-gateway, knowledge | Claim runs and return results; model calls; context packs |
| `asf-llm-gateway-core` | agent-execution, governance | Record the usage of each call with its run; budget check before each call (SD-2) |
| `asf-tool-gateway-core` | agent-execution, governance | Find out which run a token stands for; policy check on each tool call (SD-2) |
| `asf-tool-gateway-adapter-sandbox` | execution | Run tools inside the sandbox |
| `asf-channels-core` | governance, work-management, project-workflow | Tell people about gates, blocked work and results; submit approvals |

The agent worker does not depend on the tool gateway: `asf-agent-worker-adapter-mcp` connects to it as a standard MCP client.

## Runtimes: the deployable processes

| Runtime | Hosts | Why it is a separate process |
| --- | --- | --- |
| `asf-control-plane-runtime` | project-workflow, work-management, agent-execution, governance, change-delivery, quality, orchestrator, channels | Holds all authoritative state; deterministic and trusted |
| `asf-agent-worker-runtime` | agent-worker | Processes untrusted content; stateless; scales with the number of runs |
| `asf-llm-gateway-runtime` | llm-gateway | Only process with model provider credentials |
| `asf-tool-gateway-runtime` | tool-gateway | Only route from agents to tools |
| `asf-execution-runtime` | execution | Only process allowed to create sandboxes |
| `asf-knowledge-runtime` | knowledge | Indexing is heavy; agents read from it directly |

- **Two roles, one image.** `asf-control-plane-runtime` can start as `api` (REST) or `worker` (workflows and event delivery), so each scales separately without a seventh artifact.
- **Agent workers pull their work.** The orchestrator queues a run in `asf-agent-execution`. A worker claims it over HTTP, renews its lease while it works and returns the result. If the worker dies, the lease expires and another worker claims the run. After three attempts the run fails, so a run that kills its workers cannot loop forever. Workers therefore need no access to the workflow engine or the database.
- **Knowledge moves in phase 2.** In phase 1 only its artifact store is needed, so it runs inside the control plane. The orchestrator passes the few inputs an agent needs inside the task. In phase 2 it gets its own runtime and callers switch to `asf-knowledge-client`. This is an early, low-risk test of the extraction rule. The context packs of today need none of this: the tool gateway builds them from the repository of a run. An index of code, a knowledge base or memory would be added here, if the [measurement of the packs](../verification.md) supports it.
- **Generated code never runs in the agent worker.** It runs in a sandbox, reached through the tool gateway.
- **Sandboxes hold no credentials.** The execution process clones the repository outside the sandbox and copies the files in. When the work is done, the result leaves as a diff; `asf-change-delivery` pushes the branch and opens the pull request.

### From a tool call to a diff

```mermaid
sequenceDiagram
    autonumber
    participant AW as Agent worker
    participant TG as Tool gateway
    participant AE as Agent execution
    participant EX as Execution

    AW->>AE: Claim run
    AE-->>AW: Task and run token
    AW->>TG: Call tool (MCP, run token)
    TG->>AE: Which run is this?
    AE-->>TG: Role, repository, earlier changes
    TG->>AE: Admit the call
    AE-->>TG: Admitted, denied or already done
    TG->>EX: First call only: create sandbox
    TG->>EX: Run command in sandbox
    TG->>AE: Report how it ended
    AW->>AE: Report success
    AE->>EX: Collect changes, destroy sandbox
```

- **A run token belongs to one attempt.** It is checked on every call and stops working when the run ends or another worker takes it over. The database stores only its hash.
- **The control plane collects the changes, not the worker.** What is stored is what is in the sandbox, whatever the agent claims.
- **Every attempt gets its own sandbox.** The next stage starts from a fresh one with the collected changes applied. If a sandbox is lost, the work in it is lost too, and the run starts over in a new attempt.
- **Sandboxes clean up after themselves.** Each container ends when its lifetime is over, and the control plane removes the sandbox of a replaced attempt shortly after the new one is claimed. The execution process therefore needs no database.

## Orchestrator design

The orchestrator has two modules, to keep decisions apart from the workflow engine.

- `asf-orchestrator-core` is a plain Java interpreter. Given a compiled workflow definition and what just happened, it returns the next action: start a stage, open a gate, block, complete. It is unit tested without an engine.
- `asf-orchestrator-dbos` hosts the workflows, carries out each action as durable steps and starts workflows from domain events.

If the engine changes, the second module is rewritten and the first one stays.

### Why DBOS

DBOS Transact is an MIT-licensed library that stores workflow state in PostgreSQL. The factory already needs PostgreSQL, so there is no extra server to run. Temporal has a longer production record and better tools for changing running workflows, but needs its own cluster or a paid service. Reconsider it if several teams start to depend on the engine, or if PostgreSQL becomes the bottleneck.

### A workflow runs only until the next wait

A work item can wait days for an approval. Instead of one workflow per work item that sleeps all that time, each event starts a short workflow. It performs one transition and ends when it has to wait, whether for an agent run or for a gate. The event that ends the wait starts the next one.

```mermaid
sequenceDiagram
    autonumber
    participant WM as Work management
    participant OB as Outbox
    participant OR as Orchestrator (DBOS)
    participant AE as Agent execution
    participant AW as Agent worker

    WM->>OB: IntentReceived
    OB->>OR: Start workflow, ID = event ID
    OR->>WM: Enter stage implement
    OR->>AE: Queue run
    Note over OR: Workflow ends
    AW->>AE: Claim run
    AW->>AE: Return result
    AE->>OB: RunCompleted
    OB->>OR: Start next workflow
```

This avoids two limits of the open source version of DBOS:

- **Waiting costs memory.** A waiting DBOS workflow holds a thread unless suspend mode is on, which needs a paid extension. Here nothing waits inside a workflow.
- **Workflows are tied to a code version.** DBOS resumes a workflow only on the application version that started it. Workflows that last seconds rarely cross a release.

It also sets three rules:

1. The event ID is the workflow ID, so an event delivered twice starts one workflow.
2. Steps run at least once, so every command the orchestrator sends must be idempotent.
3. Progress lives in the owning contexts, not in the engine. A work item knows its stage; a run knows its status.

### Operating DBOS

- **Executor IDs.** Without the paid Conductor service, DBOS itself recovers only the workflows of its own executor ID, when the process starts. The ID is the host name unless `ASF_EXECUTOR_ID` is set, which a container keeps when it restarts, so nothing has to be configured per replica. The workflows of a replica that does not come back are taken over by any other one: a sweep resumes what has been open for more than two minutes, and gives up a workflow after five takeovers (`AbandonedTransitions`). `deploy/upgrade.sh` replaces all control planes, and only when no workflow is open, so a new release never has workflows of an older application version to recover.
- **Application version.** Set `dbos.application.version` explicitly and change it only when the steps of a workflow change. Before such a release, let running workflows finish.

Eval suites are to run here too, as workflows on a separate queue. They need the same sandboxes, agent workers and retries as delivery work. Suites, grading and scores stay in `asf-quality`. The first slice runs them without workflows: each run of a task is a run without a work item, and a sweep of the control plane requests, grades and ends them, as nothing here waits inside a workflow.

## Event ownership

Each event is a record in the `api` module of the project whose state it describes. That project writes it to the outbox in the same transaction as the state change. Projects in the same process share one outbox table, in the `platform` schema. Delivery is at least once and in no guaranteed order.

| Module | Events |
| --- | --- |
| `asf-work-management-api` | IntentReceived, PlanCreated, RequirementChanged, IterationPlanned, IterationStarted, IterationClosed |
| `asf-agent-execution-api` | RunStarted, RunCompleted, RunFailed, DefectsFound, ModelUsageRecorded, ToolInvoked |
| `asf-governance-api` | SpecApproved, GateRequested, GateDecided, BudgetExceeded |
| `asf-change-delivery-api` | ChangeSetProposed, PullRequestOpened, PullRequestMerged, DeploymentCompleted |
| `asf-project-workflow-api` | WorkflowDefinitionPublished |

The overview names the orchestrator as the emitter of run, plan, change set and iteration events. Here the orchestrator asks the owning context to change state, and that context emits the event. The orchestrator has no database of its own, so it could not honour the transactional outbox pattern.

## Maven setup

The root `../../pom.xml` is both the parent and the aggregator. Each main project has a small aggregator POM that inherits from it, and the submodules inherit from that. Versions and plugin configuration are declared once, in the root. This is a shortened version of the [actual root POM](../../pom.xml).

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>dev.asf</groupId>
  <artifactId>asf</artifactId>
  <version>0.1.0-SNAPSHOT</version>
  <packaging>pom</packaging>

  <modules>
    <module>asf-platform</module>
    <module>asf-governance</module>
    <!-- one entry per main project -->
    <module>asf-control-plane-runtime</module>
    <module>asf-e2e-tests</module>
    <module>asf-architecture-tests</module>
  </modules>

  <properties>
    <maven.compiler.release>25</maven.compiler.release>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
    <spring-boot.version>4.2.0</spring-boot.version>
    <dbos.version>1.4.0</dbos.version>
    <enforcer.version>3.7.0</enforcer.version>
  </properties>

  <dependencyManagement>
    <dependencies>
      <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-dependencies</artifactId>
        <version>${spring-boot.version}</version>
        <type>pom</type>
        <scope>import</scope>
      </dependency>
      <dependency>
        <groupId>dev.dbos</groupId>
        <artifactId>transact-spring-boot-starter</artifactId>
        <version>${dbos.version}</version>
      </dependency>
      <!-- plus one entry per asf-* module, with ${project.version} -->
    </dependencies>
  </dependencyManagement>

  <build>
    <pluginManagement>
      <plugins>
        <plugin>
          <groupId>org.apache.maven.plugins</groupId>
          <artifactId>maven-enforcer-plugin</artifactId>
          <version>${enforcer.version}</version>
          <executions>
            <execution>
              <id>framework-free</id>
              <goals><goal>enforce</goal></goals>
              <configuration>
                <rules>
                  <bannedDependencies>
                    <excludes>
                      <exclude>org.springframework*</exclude>
                      <exclude>dev.dbos</exclude>
                      <exclude>com.anthropic</exclude>
                      <exclude>io.modelcontextprotocol.sdk</exclude>
                      <exclude>org.postgresql</exclude>
                    </excludes>
                  </bannedDependencies>
                </rules>
              </configuration>
            </execution>
          </executions>
        </plugin>
      </plugins>
    </pluginManagement>
  </build>
</project>
```

A `core` module activates the rule by naming the plugin, and its dependency list shows its place in the architecture. This is how `asf-governance-core` will look:

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <parent>
    <groupId>dev.asf</groupId>
    <artifactId>asf-governance</artifactId>
    <version>0.1.0-SNAPSHOT</version>
  </parent>
  <artifactId>asf-governance-core</artifactId>

  <dependencies>
    <dependency>
      <groupId>dev.asf</groupId>
      <artifactId>asf-platform-kernel</artifactId>
    </dependency>
    <dependency>
      <groupId>org.albertsanso</groupId>
      <artifactId>commons-core</artifactId>
    </dependency>
    <dependency>
      <groupId>dev.asf</groupId>
      <artifactId>asf-project-workflow-api</artifactId>
    </dependency>
    <dependency>
      <groupId>dev.asf</groupId>
      <artifactId>asf-agent-execution-api</artifactId>
    </dependency>
  </dependencies>

  <build>
    <plugins>
      <plugin>
        <groupId>org.apache.maven.plugins</groupId>
        <artifactId>maven-enforcer-plugin</artifactId>
      </plugin>
    </plugins>
  </build>
</project>
```

The architecture is enforced at three levels:

| Level | Enforces |
| --- | --- |
| Maven module graph | No access to code that is not a declared dependency; no cycles |
| Enforcer rule on `api`, `core` and the kernel | No frameworks, including transitive ones |
| ArchUnit rules in `asf-architecture-tests` | Package and access rules inside a context, such as `domain` not using `application` |

Useful commands: `mvn -pl asf-governance/asf-governance-core -am verify` builds one module and what it needs; `mvn -pl asf-llm-gateway/asf-llm-gateway-runtime -am package` builds one deployable.

Use Maven 3.9 or later 3.x. On Dec 12, 2026, the newest Maven 4 version on Maven Central is still a release candidate. The first slice builds and passes its tests with the Spring Boot, DBOS and Enforcer versions above.

## Java 25 guidelines

Java 25 is a long-term support release, which suits a platform that has to keep old workflow versions running.

| Feature | Where to use it |
| --- | --- |
| Records | Commands, events, DTOs and value objects in `api` and the kernel |
| Sealed interfaces and pattern matching | Work item states, interpreter actions, gate outcomes; the compiler reports unhandled cases |
| Virtual threads | Blocking I/O in the gateways, the agent worker and workflow steps, instead of reactive code |
| Scoped values | Carrying run ID, trace ID and budget context through a call |
| Structured concurrency | Not yet: it is still a preview feature in Java 25 |

Java Platform Module System descriptors (`module-info.java`) are left out. Maven modules and ArchUnit already give the needed boundaries.

**Consequence for the agent loop.** The overview lists the Claude Agent SDK, the OpenAI Agents SDK and LangGraph as options for agent workers. These target Python and TypeScript, so a Java worker needs an in-house loop, which the overview also lists. `asf-agent-worker-core` is that loop. Because workers claim runs over the REST API of `asf-agent-execution`, a worker in another language could replace it later without changes to the control plane.

## Mapping from the overview

Every component of the overview has a home:

| Overview component | Module |
| --- | --- |
| Intake and spec service | `asf-work-management-core` (`intake`); the Analyst agent drafts the spec |
| Orchestrator | `asf-orchestrator-core`, `asf-orchestrator-dbos` |
| Policy and gate engine | `asf-governance-core` (`policy`, `risk`, `gate`) |
| Agent registry | `asf-agent-execution-core`, `../../config/agents` |
| Budget and quota service | `asf-governance-core` (`budget`) |
| Agent workers | `asf-agent-worker` |
| LLM gateway | `asf-llm-gateway` |
| Tool gateway | `asf-tool-gateway` |
| Context and memory service | `asf-knowledge-core` (`context`, `memory`) |
| Sandbox manager | `asf-execution-core` (`sandbox`) |
| Build and test runners | `asf-execution-core` (`runner`) |
| Preview environments | `asf-preview`; `asf-execution` runs the application and the door to it |
| Code index | `asf-knowledge-core` (`codeindex`), `asf-knowledge-adapter-scip` |
| Knowledge base | `asf-knowledge-core` (`kb`) |
| Artifact store | `asf-knowledge-core` (`artifact`), `asf-knowledge-adapter-s3` |
| Event log | `asf-platform-messaging`; audit view in `asf-governance-core` (`audit`) |
| Eval harness | `asf-quality-core` (`eval`), eval workflow in `asf-orchestrator-dbos` |
| Observability | `asf-platform-observability` |
| Identity and secrets | `asf-platform-security` |
| Workflow catalogue | `asf-project-workflow`, `config/workflows` |
| Requirements and iteration service | `asf-work-management-core` (`requirement`, `iteration`) |

### Differences from the suggested repository layout

| Overview layout | This proposal | Reason |
| --- | --- | --- |
| One `domain/` for all entities | One `core` per context | A shared domain module would let any context use any entity, which removes the boundaries |
| `control-plane/` split by component | Split by bounded context | Registry and runs, or policy and budgets, change together and share data |
| `agents/<role>/` as code | `config/agents/<role>/<version>/` | Roles are data on top of one loop |
| `integrations/` with all vendors | Adapters inside the project that owns the port | A vendor change stays within one project |
| `api/` with public REST and event schemas | `rest-api` and `api` per project, aggregated by the runtime | Contracts live next to their owner |

## Build order

Phases follow the roadmap in the overview.

| Phase | Modules added | Total | Outcome |
| --- | --- | --- | --- |
| 1. Foundations | Platform, orchestrator, agent worker, both gateways, execution with Docker, and the minimum of project-workflow, work-management, agent-execution, governance and knowledge | 53 | A scripted workflow runs end to end on a demo repository and ends in a diff artifact, with full traces |
| 2. Assistive lane | Change delivery with GitHub, quality, the knowledge process, Kubernetes sandboxes, external MCP tools | 69 | Pull request review, test generation and build triage |
| 3. Supervised delivery | Jira, intent classifier, Slack, second model provider, project setup API | 75 | Bug fixes and features with human gates; campaigns |
| 4. Autonomous lanes | None planned; new workflows, policies and adapters where needed | 75 | Auto-merge, incidents, migrations |

Some dependencies listed under [Dependencies between projects](#dependencies-between-projects) only appear when their target does. For example, `asf-agent-execution-core` gains its dependency on `asf-quality-api` with eval-based promotion, which the first slice has.

### First slice

The first slice of phase 1 is implemented: 87 modules, packaged as five processes. An intent names a repository, and comes from the API, the portal or a label that a person sets on a GitHub issue. An Analyst agent asks what is unclear and writes a specification with acceptance criteria, which the requester approves before any code is written. The work then goes through a Coder and a Tester agent, who follow the criteria to the tests, scans and checks that the factory runs itself, a Reviewer and a Security agent that cannot change the code, and through the approval of a person where the change is risky, to done. The agents read and change the code and run commands in a sandbox, and the result is a Git patch. For a repository on GitHub the approved change is also pushed to a branch and opened as a pull request, which the factory then follows until people merge or close it, or, where a project allows it for low-risk changes, until it merges it itself: failed checks, requested changes and conflicts go back to the agents. On request it also reviews a pull request that a person wrote: two agents that cannot change it report findings, which the factory posts as one comment review, with the risk tier and suggested tests. On request it explains why the build of a person's pull request failed, and for a repository that opts in it does so by itself when the main branch breaks: an agent that cannot change anything names the cause, and the factory posts one comment. Where a repository allows it, failed jobs are run again once, so that a flaky failure costs no work. On request it also raises the test coverage of a path: one agent writes tests and a second judges them, the factory checks itself that only test code changed and that the line coverage of the repository rose, and defects that the tests show are reported and not repaired. For a repository that says how its application starts, people can start a preview of a change that waits for approval or whose pull request is open and open it in the browser, and a workflow can require that the repository's end-to-end tests pass against the running change. They reach Claude only through the LLM gateway, and the sandbox only through the tool gateway.

| Project | Modules present |
| --- | --- |
| `asf-platform` | kernel, messaging, messaging-rest-api, security, web, observability, github |
| `asf-project-workflow` | api, core, adapter-api, persistence, rest-api; definitions, drafts and publication of workflow versions, and projects with their setup and the settings of their iterations |
| `asf-work-management` | api, core, adapter-api, persistence, rest-api; work items, the requirements, backlog and iterations of projects, and the overview and figures of the work |
| `asf-agent-execution` | api, core, adapter-api, persistence, rest-api, client |
| `asf-issue-tracking` | core, persistence, adapter-github; work from GitHub issues, with their progress and questions in them |
| `asf-knowledge` | api, core, adapter-api, persistence; the artifact store, with the types and schemas of artifacts, inside the control plane |
| `asf-governance` | api, core, adapter-api, persistence, rest-api, client; budgets, risk tiers, gates about changes and about specifications |
| `asf-quality` | api, core, adapter-api, persistence, rest-api, scanner; findings, exit criteria and accepted findings, and the suites, trials, grading and comparison of agent evaluations, inside the control plane, and the program of the scanner image |
| `asf-change-delivery` | api, core, adapter-api, persistence, rest-api, adapter-github; a pull request for an approved change |
| `asf-preview` | api, core, persistence, rest-api, adapter-web; previews of changes, inside the control plane |
| `asf-orchestrator` | core, dbos |
| `asf-llm-gateway` | api, core, rest-api, client, adapter-anthropic, runtime |
| `asf-tool-gateway` | api, core, mcp-server, adapter-sandbox, adapter-mcp, runtime |
| `asf-execution` | api, core, rest-api, client, adapter-docker, egress-proxy, runtime |
| `asf-agent-worker` | core, adapter-mcp, runtime |
| `asf-control-plane-runtime` | Single module |
| `asf-e2e-tests` | Single module; starts the five processes with real sandboxes and a fake Claude endpoint |
| `asf-architecture-tests` | Single module; ArchUnit rules over the classes of every module |

What is still simplified, to be replaced as phase 1 continues:

- **Several control planes run on one host.** They share the database and a proxy (`ASF_CONTROL_PLANES`), and any of them finishes the workflows of one that is lost. That covers a process, not the host: for several machines operators bring their own load balancer and database. An upgrade still stops all of them, as two releases do not run side by side, and there is one LLM gateway and one execution process.
- **Workflows are edited as a form, and checked without agents.** Operators publish versions in the portal; the check computes every way through a definition and compares it with recent work from what was recorded. It does not say whether the new process is better. Portal versions exist only in the database, and only projects follow them.
- **A specification stands alone.** It belongs to one work item, and only its requester approves it, or the owner of the requirement that it implements, whose criteria it must keep. Which tests cover a criterion is what the Tester says; nothing proves it.
- **The tool policy is small**, part of each agent version in `config/agents`: an allow-list, a number of calls per run attempt and generic rules on arguments. Agent execution admits and records each call, without its content, and publishes `ToolInvoked`; there is no policy engine and no limit over time. What calls did is not kept, apart from their hashes and sizes in `tool_call`.
- **External tools only read.** Tools of configured MCP servers (`config/tool-servers.yaml`, Streamable HTTP) are offered through the tool gateway, under the rules of every tool. A person with the approver role `security` approves each one as it was seen; a changed one is withheld, and agent execution keeps the registry. There are no tools that write, which would have to wait for a gate and not be repeated with an attempt, no servers started as a process, no OAuth, no resources or prompts, and no screen for approvals. What the server does cannot be checked, and code can leave the factory in the arguments of a call.
- **Sandboxes are containers on one host or pods on a cluster.** Each has a kernel of its own from gVisor, checked before anything enters it, besides no network, no privileges, a read-only system and fixed limits; on a development machine a setting can turn the isolation off for containers. On a Kubernetes cluster, whose nodes the operator configures, sandboxes spread over several nodes. There is no queue for capacity, the processes themselves stay on one host, and virtual machines (Kata) are accepted but not tested.
- **Sandboxes have no network, unless their repository lists hosts.** A repository may name hosts in `egress` (`config/repositories.yaml`). Its sandboxes then run on an internal network whose only other member is a proxy of their own (`asf-execution-egress-proxy`): `CONNECT` to the listed hosts only, never to a private address, TLS not opened, every request recorded in the control plane (`agent_execution.egress_request`). Without a list the image of a repository must already hold its dependencies. The proxy cannot tell downloads from uploads to an allowed host; a read-only mirror of registries is a later step.
- **Previews are one application, for a few people.** It is started by one command, without companion services or data that survives a new version, serves only requests and answers (no WebSockets), and loads nothing from elsewhere. People with an account start it; nothing starts by itself, and screenshots are not compared.
- **Run traces are computed, not stored.** `GET /runs/{id}/trace` merges what the contexts record anyway (context packs, model and tool calls, refused requests, artifacts) into steps; there is no table of steps, and how long the model took to answer is not among them. Content of a step is a read of the transcript. A replay is a run without a work item that starts from the changes and reports of the repeated one; it proves nothing about it, as the model answers anew. Only operators and auditors see any of it.
- **The artifact store is small.** Stages pass a report and a change set, stored as versioned, immutable artifacts in PostgreSQL, each validated against the schema of its type (`config/artifact-types`); a stage that runs again adds a version. Transcripts are not artifacts: they are stored with the model calls (`agent_execution.model_call_content`), readable by operators and auditors only, and deleted 90 days after the work item ends. A specification, a plan and the change of a single task are artifacts too. There is no object storage and no process of its own for knowledge. A change set is the raw patch (`change-set@2.0.0`), byte for byte whatever the encoding of its files, up to a configured size, 20 MB by default. The run still keeps its output; its old patch columns are no longer written.
- **Context packs are small, and not part of knowledge.** An agent version may set a size (`context.tokens`), and the tool gateway then builds a pack for each run from the commit in its sandbox: standards files, a map of the repository and the titles of decision records, ranked by fixed rules. Agent execution records its parts without their content. There is no search, no code index, no knowledge base and no memory of earlier work.
- **The audit trail is small.** `governance.audit_entry` is an append-only journal, written in the transaction of each event and refused changes by triggers, and `GET /work-items/{id}/provenance` and `GET /commits/{sha}/provenance` compose the trail of a change from it and from the records of the contexts. There is no separate audit context, no store that only the journal may write to, no chain of hashes, no retention, and no screen or export: an administrator of the database can change it, and a release has an audit pack of its own, described next.
- **Releases are one aggregate of change delivery.** A release holds one commit per repository on GitHub, is held until what is open is explained, is signed off by approver roles with passwords, tagged, and followed to production by polling deployments or by reports of pipelines, with an audit pack where the workflow asks. It withholds a tag and never a deployment, releases only the branch that pull requests go to, and a signature proves nothing to somebody who does not trust the factory and its database.
- **Long conversations are summarised, in one way only.** From 150,000 input tokens (`ASF_LLM_COMPACT_AT_TOKENS`, `0` for never) the model writes a summary that takes the place of the earlier turns, by the compaction of the Claude API (beta); the worker repeats the task and goes on. The size is one for all agents, the latest turns are not kept word for word, and another provider would need its own way. A run still ends after 100 model calls, a summary included.
- **The LLM gateway redacts, forwards and meters.** It holds the credentials, sends each call to the model and effort of the agent version of its run, and reports the usage and cost of each call, which agent execution stores with the run. Before each call it checks the budgets with governance. It replaces secrets in the prompts and tool results, and optionally email addresses, IBANs and payment card numbers, with placeholders, by known formats only; see the README. Caching is missing.
- **The agent registry is small.** Each version of a role is a folder `config/agents/<role>/<version>/` with a prompt and its model, effort, tools, limit and rules, which the control plane publishes at startup and hands to the other processes run by run, or is published by an operator, based on another version and without a pull request; one with more tools than any approved version waits for a second operator. New roles, report types and argument rules need a folder. A work item keeps the versions it started with. New work gets the version that a person released. For a role with a suite of golden tasks (`config/suites`, only the Coder so far) a new version must pass an evaluation against the released one. A canary gives a version the work of chosen repositories first and ends by itself on clear failures; it is chosen by repository and not by risk tier, is compared with the earlier work of the released version in the same repositories without a verdict, and a person releases it. There are no shadow runs.
- **Identities are keys and tokens in files.** Each process signs its calls with its own key and API users have a token with the role `requester` or `operator` and, to decide at gates, the approver roles `code-owner` and `security`; every receiver refuses what its rules do not allow. All agent workers share one identity, keys and users are read at startup, and there is no sign-in with an identity provider: people sign in to the portal with a name and a password from the users file, which starts a session of 12 hours, and an operator of the machine sets and resets passwords with a script. TLS is left to configuration; the processes listen only on the local machine by default.
- **Only the Tester sends work back.** Defects it finds return to the Coder for at most 3 rounds. A person can answer or retry blocked work, which runs the blocked stage again; who did so, and every other action of a person, is in the audit journal, as are the decisions at gates.
- **Budgets are in US dollars**, per work item and per run. A project can set both for its new work. There are no budgets per role, no limit on what a project spends in total, no limits on tokens or time, and nothing but a message to operators reacts to `BudgetExceeded`.
- **The portal has eight kinds of pages**: the dashboard with the work items behind its figures, work items, approvals, a form for intents, projects with their setup, their backlogs and iterations, the agents with their versions, evaluations, canaries and releases, and campaigns. It uses the public API and asks again every 5 seconds. Accepting findings, changing budgets, replaying events and asking for reviews or tests still need the API, and there are no screens yet for workflows or runs.
- **The policy is path rules and thresholds**, in one folder per version, `config/policies/<version>/`: the risk tiers, which agents can raise but not lower, and the approver roles that each tier needs at least. The control plane evaluates them itself. A version is published at startup if its own examples pass and it keeps the mandatory rules; people compare it with the active one on past work, and one with the approver role `security` activates it. Assessments and gates name their version. One policy holds for all repositories; a risk class of a project adds to it. Its conditions are paths, kinds of files and size, and it is activated through the API only. A gate is part of a stage in a workflow definition, which can ask for more approvals than the policy and not for fewer. Approvers, requesters and operators can be told in Slack, where gates can be approved too (`asf-channels`); the portal lists what waits for them. There are no ChatOps commands, and no other chat system. `DONE` says that a change is approved, and for a repository with pull requests that people merged its pull request; while it is open the work item is `IN_REVIEW`.
- **Change delivery opens and follows one pull request.** It merges only where a project allows tier 0 or 1 and every condition of `automatic-merge` holds. It pushes one branch `asf/<work item>` and opens one pull request, with a GitHub App whose installation tokens last an hour at most and are held only by the control plane. The work item is `IN_REVIEW` while it is open, `DONE` once it is merged and `CANCELLED` when people close it. The control plane polls GitHub at an interval (default two minutes); there are no webhooks, so feedback arrives up to one interval late. Failed checks of the latest commit (with the end of their logs), reviews that request changes from someone who may write, and conflicts with the base branch send the work back to the first stage; a round starts from what the branch holds, people's commits included, and adds commits on top of it without forcing a push. Those who committed to the branch do not approve its gate. The factory does not answer review comments, re-request reviews or update a branch that lags its base without a conflict, it does not follow pull requests that people opened, and only GitHub is supported.
- **Builds are diagnosed and never repaired.** Only GitHub Actions jobs are run again, a flaky test is recognised only by a repetition of its job, pull requests from forks are not diagnosed, and a second, different failure while the main branch is already broken gets no diagnosis of its own.
- **Reviews of pull requests of people start only on request**, through the API, for pull requests of the repository itself (not of forks). The factory's scans do not run on them, a finding is not recognised across commits by code (the agents are asked about the earlier ones), and a review is advice that holds nothing.
- **The dashboard compares two periods.** Lead time, acceptance without changes and cost per merged pull request, each with the period before and the work items behind it, open work by stage, what a person can act on and active iterations are computed on request, without a read model. There are no trends and no targets. Escaped defects wait for `respond-to-incidents`, deployments for `sign-off-releases`, figures per agent version for `add-agent-console`.
- **Requirements and iterations live in the factory alone.** A requirement has versions, criteria and an order in the backlog of its project, becomes work items in continuous flow or in a timeboxed iteration with an approved scope, and is delivered when tests cover its criteria, as the Tester says. There is no import from Jira or another tracker, no owner check beyond access to the project, no dependency between projects, no velocity that is learned from earlier iterations, and at most one iteration runs per project. Effort is a number of work items times amounts that people set. *Delivered* means merged and *deployed* means in production; a check after a deployment comes with `respond-to-incidents`.
- **Campaigns are small.** An operator makes one change across the configured repositories: the factory searches them for an advisory, a dependency or a text without a model, the start approves the brief, and each repository gets an ordinary work item. A pilot runs first, limits per project and in all hold the rest back, and failures or a budget stop it. There are no codemods, no campaign starts by itself, the brief of a started one cannot change, transitive Maven dependencies are not resolved, and there are no messages in Slack.
- **Tasks exist only within one work item.** In the workflow `planned`, a Planner splits an approved specification into at most 12 tasks with dependencies (`TaskPlan` in `asf-work-management`). Agents carry them out in parallel, the factory merges them one by one, and one pull request holds the result. Nobody approves or edits a plan, a blocked task is answered only when the others have ended, and the queue of runs is first come, first served. There are no estimates.
- **Workflow definitions are linear stages with a rework limit**, of which one can run the tasks of a plan in parallel, read from `config/workflows` when the control plane starts. A project chooses one of the published versions as its template. There is no inheritance, no editing and no publishing without a restart.
- **Projects separate people and work, not the factory.** A project names repositories, members, approvers, a risk class, a workflow version and budgets. Requesters see only their projects and the default one, which holds everything without a project; operators and auditors see all. There are no groups, no operators per project, reviews and requests for tests follow one workflow for all, work cannot move between projects, and a project cannot be deleted.
- **Telemetry goes to the operator's tools.** Each run has a trace across the five processes, without content; the control plane counts metrics of flow, quality and cost, and each process reports its health. Nothing is exported without a collector. Logs are not shipped, there are no dashboards or alerts, and the content of a run cannot be read back.

When Claude's safety classifiers decline a request, the gateway lets the API retry it on another Claude model (the server-side `fallbacks` option, in beta). `Completion.model` tells which model answered.

See the [README](../../README.md) to build and run it.

### Cost of this structure

Seventy-six modules is a lot for a small team: more POMs, slower IDE imports and more places to look. Two measures keep it manageable:

- **Create modules only when their phase needs them**, from a Maven archetype so that every module is identical.
- **Merge before you split.** If phase 1 feels heavy, combine `rest-api` and `persistence` of a context into one `<project>-adapters` module. Keep `api` and `core` separate in all cases, because those carry the boundaries and are expensive to untangle later.

## Open decisions

1. **Build or buy the LLM gateway.** With a product such as LiteLLM, `asf-llm-gateway` shrinks to `api`, `client` and a thin adapter. Budget checks and metering are still needed.
2. **Location of `../../config`.** Same repository at first, for simplicity. A separate repository gives stricter access control and its own release cycle, and fits the overview's "config repo" better.
3. **Names.** `dev.asf` and the `asf-` prefix are placeholders. Renaming gets harder with every module, so settle them soon.
4. **Long model calls.** *Settled by the change `stream-model-responses`:* the gateway streams heartbeats to the worker, not the answer. A call that takes longer than the heartbeat interval is answered with an event stream that ends with the whole answer or the failure, and a call whose worker is gone is stopped.
