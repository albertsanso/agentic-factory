# Agentic software factory: technical overview

Dec 12, 2026

## Executive summary

An agentic software factory (ASF) is a platform where LLM-based agents turn intents (features, bugs, incidents, upgrades) into reviewed, tested and deployable code changes. They do this through a repeatable, governed pipeline instead of ad-hoc chat sessions.

The core architectural stance: **agents are non-deterministic, untrusted workers running inside a deterministic, auditable control plane.** The control plane owns workflow state, policy, budgets and human gates. Agents only touch the world through gateways (models, tools, sandboxes), and every output is a versioned artifact with provenance.

Key design decisions this overview recommends:

- **Durable workflow orchestration** (not free-form agent chat) as the backbone, so runs survive crashes, can be replayed and are observable step by step.
- **Spec-first delivery**: every change traces back to an intent, a specification and testable acceptance criteria.
- **Risk-tiered autonomy**: low-risk changes can merge automatically after green checks; high-risk changes always stop at a human gate.
- **Isolation by default**: ephemeral sandboxes per run, scoped short-lived credentials, no direct production access.
- **Evals as a release gate for the factory itself**: new agent, prompt or model versions ship only after passing regression suites.
- **Integrate, don't replace**: Git, CI/CD, issue trackers and observability stay the system of record.

## Scope and design principles

The factory covers the software delivery lifecycle from intent to verified deployment. It is a platform, not a single agent.

**In scope:** intake and specification, planning, design, implementation, testing, review, security checks, release preparation, post-deploy verification, and fleet-wide maintenance campaigns.

**Out of scope:** replacing source control, CI/CD or the issue tracker; autonomous production operations beyond what an approved runbook allows; product strategy decisions.

### Principles

1. **Deterministic shell, probabilistic core.** Workflow state, transitions, retries and gates live in code. LLMs make decisions only inside bounded steps with typed inputs and outputs.
2. **Artifacts over conversations.** Agents hand off through structured, versioned artifacts (spec, plan, change set, test report), not shared chat history.
3. **Least privilege.** Each agent role gets an explicit tool allow-list, repository scope and time-boxed credentials.
4. **Human on the loop, scaled by risk.** Gate strictness follows the risk tier of the change, not the agent's confidence.
5. **Traceability end to end.** Any line of merged code links back to its intent, spec, run, prompts, model version and approvals.
6. **Evaluate continuously.** Agent quality is measured with offline suites and online signals, the same way service reliability is.
7. **Vendor and model agnostic.** Models, agent frameworks and tools sit behind ports so they can be swapped.
8. **Cost is a first-class constraint.** Every run carries a budget; overruns stop or escalate the run.

### Key terms

| Term | Meaning |
| --- | --- |
| Intent | A raw request from a person or system: feature idea, bug report, alert, CVE notice |
| Work item | The governed unit of delivery created from an intent; owns the lifecycle state |
| Run | One execution of an agent on a task, with its steps, tool calls, cost and outcome |
| Gate | A checkpoint that must pass (automated check or human approval) before a state transition |
| Change set | The proposed code diff plus metadata, surfaced as a pull request |
| Risk tier | Classification (0 to 3) that drives autonomy level and required approvals |

## Reference architecture

The factory is organised in six planes. Only the control plane holds authoritative state; agents are stateless workers that the orchestrator dispatches with a task, a budget and a tool scope.

```mermaid
flowchart TB
    subgraph UI["Interfaces · where people and systems submit intents"]
        direction LR
        UI1["Web portal<br/><small>intents, reviews</small>"] ~~~ UI2["IDE plugin<br/><small>in-editor tasks</small>"] ~~~ UI3["ChatOps bot<br/><small>Slack, Teams</small>"] ~~~ UI4["Issue tracker<br/><small>Jira, Linear</small>"] ~~~ UI5["Public API<br/><small>REST and events</small>"]
    end
    subgraph CP["Control plane (deterministic) · owns state, policy, budgets and gates"]
        direction LR
        CP1["Requirements<br/><small>backlog, iterations</small>"] ~~~ CP2["Orchestrator<br/><small>durable workflows</small>"] ~~~ CP3["Policy gates<br/><small>rules, approvals</small>"] ~~~ CP4["Registries<br/><small>agents, workflows</small>"] ~~~ CP5["Budgets<br/><small>token, cost caps</small>"]
    end
    subgraph AR["Agent runtime (probabilistic) · agents reach the world only via gateways"]
        direction TB
        subgraph AGS["Agents"]
            direction LR
            A1[Analyst] ~~~ A2[Planner] ~~~ A3[Architect] ~~~ A4[Coder] ~~~ A5[Tester] ~~~ A6[Reviewer] ~~~ A7[Security] ~~~ A8[Release] ~~~ A9[SRE]
        end
        subgraph GWS["Gateways"]
            direction LR
            G1["LLM gateway<br/><small>model routing, cache, redaction</small>"] ~~~ G2["Tool gateway (MCP)<br/><small>scoped tools, rate limits, audit</small>"] ~~~ G3["Context and memory<br/><small>retrieval, run memory, compaction</small>"]
        end
        AGS --> GWS
    end
    subgraph EX["Execution plane · isolated, ephemeral, no production credentials"]
        direction LR
        E1["Ephemeral sandboxes<br/><small>microVM or container per run</small>"] ~~~ E2["Build and test runners<br/><small>compile, tests, lint, SAST</small>"] ~~~ E3["Preview environments<br/><small>per-change deploys for e2e</small>"]
    end
    subgraph TC["Existing toolchain · integrated, stays the system of record"]
        direction LR
        T1["Git / SCM<br/><small>repos, PRs</small>"] ~~~ T2["CI/CD<br/><small>pipelines, deploys</small>"] ~~~ T3["Cloud runtime<br/><small>K8s, serverless</small>"] ~~~ T4["Observability<br/><small>metrics, traces</small>"] ~~~ T5["Secrets vault<br/><small>short-lived creds</small>"]
    end
    subgraph KP["Knowledge and data plane · feeds agent context, keeps provenance"]
        direction LR
        K1["Code index<br/><small>symbols, vectors</small>"] ~~~ K2["Knowledge base<br/><small>ADRs, docs, specs</small>"] ~~~ K3["Artifact store<br/><small>diffs, reports</small>"] ~~~ K4["Event log<br/><small>audit and replay</small>"] ~~~ K5["Eval store<br/><small>suites, scores</small>"]
    end
    UI -->|"intents, answers, approvals"| CP
    CP -->|"tasks with budgets and scopes"| AR
    AR -->|"tool calls through the gateway"| EX
    EX -->|"pull requests, builds, deploys"| TC
    TC -->|"indexed into context and provenance"| KP
    style CP fill:#E8EEFF,stroke:#1D4ED8,stroke-width:2px
```

<details>
<summary>Designed version of this diagram (PNG)</summary>

![Reference architecture](../images/architecture.en.png)

</details>

Requests flow top-down from interfaces to the existing toolchain. Agents read the knowledge plane through the context service, and every step writes events and artifacts back to it, which is what makes runs auditable and replayable.

## Core components

The control plane components are custom and small; most of the value and risk sits in the orchestrator, the gateways and the sandbox.

| Component | Plane | Responsibility | Implementation options |
| --- | --- | --- | --- |
| Intake and spec service | Control | Normalises intents from any channel, deduplicates, classifies type and risk, drafts the spec and acceptance criteria | Service + LLM classifier; structured output against a JSON schema |
| Orchestrator | Control | Runs each work item as a durable workflow: state machine, retries, timeouts, compensation, fan-out to agents | Temporal, Restate, Argo Workflows, AWS Step Functions; LangGraph for in-agent graphs |
| Policy and gate engine | Control | Evaluates rules on each transition (risk tier, paths touched, coverage, approvals) and opens human gates | OPA/Rego or Cedar, policies versioned in Git |
| Agent registry | Control | Catalogue of agent definitions: role, prompt version, model, tool allow-list, autonomy level, eval status | Config repo + registry service; semantic versioning per agent |
| Budget and quota service | Control | Allocates token and cost budgets per run, team and work item; enforces hard caps | Counters in Redis/Postgres fed by gateway usage events |
| Agent workers | Agent runtime | Execute a role-specific loop (plan, act, observe, reflect) for one task with typed input and output | Claude Agent SDK, OpenAI Agents SDK, LangGraph, or in-house loop |
| LLM gateway | Agent runtime | Single egress to models: routing, fallback, caching, PII and secret redaction, usage metering | LiteLLM, Portkey, Envoy-based proxy, or custom |
| Tool gateway | Agent runtime | Exposes tools to agents via MCP with per-role scopes, argument validation, rate limits and audit | MCP servers behind an authorising proxy |
| Context and memory service | Agent runtime | Builds context packs (relevant code, docs, ADRs, prior runs); manages run memory and compaction | Retrieval over code index + knowledge base; summarisation jobs |
| Sandbox manager | Execution | Provisions an isolated, ephemeral workspace per run with a repo checkout, toolchain and egress rules | Firecracker microVMs, gVisor or Kata containers on Kubernetes; hosted options such as E2B or Daytona |
| Build and test runners | Execution | Compile, unit/integration tests, linters, SAST, licence checks; return structured reports | Existing CI runners invoked by API, or in-sandbox execution for fast feedback |
| Preview environments | Execution | Per-change ephemeral deployments for end-to-end and visual checks | Kubernetes namespaces, Vercel/Netlify previews, ephemeral DBs |
| Code index | Knowledge | Symbol graph, dependency graph and embeddings for every repository, kept fresh on push | tree-sitter + LSP/SCIP indexes; pgvector or a vector DB |
| Knowledge base | Knowledge | ADRs, coding standards, runbooks, domain glossary, API docs | Docs repo + indexer; retrieval through the context service |
| Artifact store | Knowledge | Versioned specs, plans, diffs, reports, transcripts | Object storage + metadata in Postgres |
| Event log | Knowledge | Append-only domain events for audit, replay and analytics | Kafka or Postgres with outbox pattern |
| Eval harness | Cross-cutting | Runs golden tasks and regression suites against agent versions; scores quality, cost and latency | Internal harness, replayed historical tickets, SWE-bench-style tasks |
| Observability | Cross-cutting | Traces of every run, step, model and tool call; factory KPIs | OpenTelemetry with GenAI conventions; Langfuse or similar for LLM traces |
| Identity and secrets | Cross-cutting | Workload identity per run; short-lived, scoped credentials for SCM, CI and cloud | OIDC workload identity, HashiCorp Vault, cloud secret managers |
| Workflow catalogue | Control | Stores versioned workflow templates and project definitions, validates overrides against mandatory gates, compiles definitions into orchestrator workflows | Config repo + catalogue service; YAML DSL validated by JSON schema |
| Requirements and iteration service | Control | Backlog, requirement versions, iteration scope and capacity, traceability matrix, iteration reports | Built in, or synced with Jira, Linear or Azure DevOps when they stay the system of record |

## Domain model

The domain splits into seven bounded contexts. Project and workflow configuration, work management, agent execution and governance are the core domain and should be built in-house; change delivery, knowledge and quality wrap existing tools and can lean on off-the-shelf parts.

```mermaid
flowchart TB
    PW["<b>Project and workflow configuration</b><br/><small>core domain</small><br/>―――<br/><b>Project</b> · <b>WorkflowTemplate</b><br/>WorkflowDefinition · StageDefinition · GateRule"]
    subgraph ROW1["Delivery flow"]
        direction LR
        WM["<b>Work management</b><br/><small>core domain</small><br/>―――<br/><b>Requirement</b><br/><b>Iteration</b><br/>Intent<br/><b>WorkItem</b><br/>Specification<br/>AcceptanceCriterion<br/>Plan<br/>Task"]
        AE["<b>Agent execution</b><br/><small>core domain</small><br/>―――<br/>AgentDefinition<br/><b>Run</b><br/>Step<br/>ModelCall<br/>ToolInvocation<br/>ContextPack"]
        CD["<b>Change delivery</b><br/><small>supporting, integration-heavy</small><br/>―――<br/>Repository<br/><b>ChangeSet</b><br/>PullRequest<br/>Build<br/>TestReport<br/>Deployment"]
        WM -->|dispatches Runs| AE
        AE -->|produces ChangeSets| CD
    end
    subgraph ROW2["Governing and supporting contexts"]
        direction LR
        GOV["<b>Governance</b><br/><small>core domain</small><br/>―――<br/>Policy<br/>RiskAssessment<br/><b>Gate</b><br/>Approval<br/>Budget<br/>AuditEvent"]
        KN["<b>Knowledge</b><br/><small>supporting</small><br/>―――<br/><b>Artifact</b><br/>KnowledgeItem<br/>CodeIndexEntry<br/>Memory"]
        QE["<b>Quality and evaluation</b><br/><small>supporting</small><br/>―――<br/><b>EvalSuite</b><br/>EvalCase<br/>EvalResult<br/>Finding"]
        GOV ~~~ KN ~~~ QE
    end
    PW -->|defines stages and gates| WM
    WM -->|guarded by| GOV
    AE -->|reads context packs from| KN
    CD -->|verified with findings by| QE
    classDef core fill:#E8EEFF,stroke:#1D4ED8,stroke-width:2px
    classDef support fill:#FFFFFF,stroke:#94A3B8
    class PW,WM,AE,GOV core
    class CD,KN,QE support
    style ROW1 fill:#F8FAFC,stroke:#CBD5E1,stroke-dasharray:4 4
    style ROW2 fill:#F8FAFC,stroke:#CBD5E1,stroke-dasharray:4 4
```

<details>
<summary>Designed version of this diagram (PNG)</summary>

![Domain model](../images/domain-model.en.png)

</details>

A work item is the unit of governance: it owns the lifecycle, while runs are disposable attempts that can be retried or replaced. Eval results also feed governance, since gates can require a minimum agent eval score.

### Entity catalogue

| Entity | Context | Description | Key attributes |
| --- | --- | --- | --- |
| Intent | Work management | Raw request from a person or system before triage | source, channel, requester, raw text, received at |
| WorkItem (root) | Work management | Governed unit of delivery; owns lifecycle state | id, type (feature, bug, heal, campaign, incident), state, risk tier, owner, repos in scope |
| Specification | Work management | What and why, constraints, non-goals; versioned | version, summary, constraints, approved by |
| AcceptanceCriterion | Work management | Testable condition of done, ideally Given/When/Then | text, linked tests, status |
| Plan | Work management | Ordered task DAG for a work item | version, tasks, dependencies, estimate |
| Task | Work management | Smallest unit dispatched to one agent role | role, inputs, expected artifact type, state |
| AgentDefinition | Agent execution | Versioned agent role configuration | role, version, model, prompt ref, tool scopes, autonomy level, eval status |
| Run (root) | Agent execution | One execution of an agent on a task | agent version, task, status, budget, cost, start and end, trace id |
| Step | Agent execution | One iteration of the agent loop | index, reasoning summary, outcome |
| ModelCall | Agent execution | One request to a model through the gateway | model, tokens in and out, latency, cost, cache hit |
| ToolInvocation | Agent execution | One tool call through the tool gateway | tool, arguments hash, result status, policy decision, idempotency key |
| ContextPack | Agent execution | Curated context assembled for a run | sources, token count, trust labels |
| Repository | Change delivery | Target codebase reference | URL, default branch, owners, criticality |
| ChangeSet (root) | Change delivery | Proposed diff plus rationale | base commit, diff ref, files touched, notes, run id |
| PullRequest | Change delivery | Change set published to SCM | number, status, reviewers, checks |
| Build / TestReport | Change delivery | CI execution and its structured results | status, failed tests, coverage delta |
| Deployment | Change delivery | Release of merged changes to an environment | environment, version, flag state, status |
| Policy | Governance | Versioned rule set evaluated at transitions | id, version, rules, scope |
| RiskAssessment | Governance | Computed risk tier with reasons | tier, factors, computed at |
| Gate (root) | Governance | Checkpoint on a transition | type (auto or human), required approvers, status, decided at |
| Approval | Governance | Human or automated decision on a gate | approver, decision, comment, timestamp |
| Budget | Governance | Token, cost and time limits | limit, consumed, scope (run, work item, team) |
| AuditEvent | Governance | Immutable record of every state change and side effect | actor, action, subject, payload hash, timestamp |
| Artifact (root) | Knowledge | Any versioned output: spec, plan, design note, report | type, version, schema, storage ref, produced by |
| KnowledgeItem | Knowledge | ADR, standard, runbook, glossary entry | type, owner, last reviewed |
| Memory | Knowledge | Durable lessons from prior runs, scoped per repo or team | scope, content, source runs, expiry |
| EvalSuite / EvalCase | Quality | Golden tasks with expected outcomes | suite version, cases, graders |
| EvalResult | Quality | Score of an agent version on a suite | agent version, pass rate, cost, latency, safety score |
| Finding | Quality | Issue raised by review or security agents | severity, rule, location, status |
| Project (root) | Project and workflow | Product or service delivered by the factory | id, name, repos, owners, risk class, active workflow definition |
| WorkflowTemplate (root) | Project and workflow | Reusable, versioned process blueprint: Simple, Standard, Regulated or custom | name, version, base template, stages, gate rules, defaults |
| WorkflowDefinition | Project and workflow | A template bound to one project, with project-level overrides | project, template version, overrides, approvers, budgets, iteration settings |
| StageDefinition | Project and workflow | One stage of a workflow: who acts, what it must produce, when it is done | id, agents, required artifacts, exit criteria, loop limits, gate rule |
| GateRule | Project and workflow | Declarative gate configuration that the policy engine turns into Gates | type (auto or human), approvers, conditions, signature required, separation of duties |
| Requirement (root) | Work management | Versioned, prioritised need delivered by one or more work items, possibly across iterations | id, level (epic, feature, story), version, priority, status, acceptance criteria |
| Iteration (root) | Work management | Increment that commits to a set of requirements and closes with a verified report | goal, mode (timeboxed, scope-boxed), start and end, capacity, committed requirements, status |

### Core relationships

```mermaid
erDiagram
    WORKFLOW_TEMPLATE ||--o{ WORKFLOW_DEFINITION : "instantiated as"
    WORKFLOW_TEMPLATE ||--|{ STAGE_DEFINITION : defines
    STAGE_DEFINITION ||--o| GATE_RULE : "guarded by"
    PROJECT ||--|| WORKFLOW_DEFINITION : "runs under"
    PROJECT ||--o{ REQUIREMENT : owns
    PROJECT ||--o{ ITERATION : "delivered in"
    ITERATION }o--o{ REQUIREMENT : commits
    REQUIREMENT ||--|{ ACCEPTANCE_CRITERION : "accepted by"
    INTENT }o--o| REQUIREMENT : "creates or updates"
    INTENT }o--|| WORK_ITEM : "creates or joins"
    REQUIREMENT ||--o{ WORK_ITEM : "implemented by"
    ITERATION ||--o{ WORK_ITEM : contains
    WORK_ITEM ||--|| SPECIFICATION : has
    WORK_ITEM ||--o| PLAN : has
    PLAN ||--|{ TASK : contains
    TASK ||--o{ RUN : "executed by"
    AGENT_DEFINITION ||--o{ RUN : instantiates
    RUN ||--|{ STEP : contains
    STEP ||--o{ MODEL_CALL : makes
    STEP ||--o{ TOOL_INVOCATION : makes
    RUN ||--o| CHANGE_SET : produces
    CHANGE_SET }o--|| REPOSITORY : targets
    CHANGE_SET ||--o| PULL_REQUEST : "published as"
    PULL_REQUEST ||--o{ BUILD : triggers
    BUILD ||--o| TEST_REPORT : produces
    CHANGE_SET ||--o{ FINDING : "reviewed with"
    WORK_ITEM ||--|| RISK_ASSESSMENT : "classified by"
    WORK_ITEM ||--|| BUDGET : "limited by"
    WORK_ITEM ||--o{ GATE : "guarded by"
    GATE_RULE ||--o{ GATE : configures
    POLICY ||--o{ GATE : constrains
    GATE ||--o{ APPROVAL : collects
    EVAL_SUITE ||--|{ EVAL_CASE : contains
    AGENT_DEFINITION ||--o{ EVAL_RESULT : "scored by"
```

### Work item lifecycle

```mermaid
stateDiagram-v2
    [*] --> Received
    Received --> Specifying
    Specifying --> AwaitingSpecApproval : tier 2 or 3
    Specifying --> Planning : tier 0 or 1
    AwaitingSpecApproval --> Planning : approved
    AwaitingSpecApproval --> Specifying : changes requested
    Planning --> Implementing
    Implementing --> Verifying : change set ready
    Verifying --> Implementing : tests or review failed
    Verifying --> AwaitingMergeApproval : tier 2 or 3
    Verifying --> Merging : tier 0 or 1
    AwaitingMergeApproval --> Merging : approved
    AwaitingMergeApproval --> Implementing : changes requested
    Merging --> Deployed
    Deployed --> Done : verification passed
    Deployed --> Implementing : regression found
    Specifying --> Blocked : clarification needed
    Implementing --> Blocked : budget or loop limit hit
    Blocked --> Specifying : answered
    Blocked --> Implementing : unblocked
    Blocked --> Cancelled
    Done --> [*]
    Cancelled --> [*]
```

Each transition is a workflow step guarded by the policy engine, so the state machine above is also the map of where gates can sit.

This lifecycle is the one the Standard workflow template defines. The Simple template skips the spec approval and design states; the Regulated template adds a signed approval at every transition. The next section explains how templates are configured.

## Workflows and iterations

Each project runs under a **workflow** chosen from a catalogue of templates, which decides the stages, the agents in each stage, where human gates sit and how much autonomy agents get. Delivery happens in **iterations**: each one commits to a set of requirements and closes with a verified increment and a coverage report.

### Workflow model

Three levels separate reuse from execution:

1. **WorkflowTemplate**: a reusable, versioned blueprint (Simple, Standard, Regulated or custom) published in the workflow catalogue.
2. **WorkflowDefinition**: a template bound to one project, with project-level overrides such as repos, approvers, budgets and extra gates. It pins a template version.
3. **Workflow instance**: the orchestrator's running workflow for one work item or iteration, created from the definition version in force when it started.

The orchestrator does not hard-code the delivery flow; it interprets the definition. Changing a project's process is therefore a configuration change, reviewed like code, not a platform release.

### Template catalogue

| Template | Use it for | Stages | Human gates | Agent autonomy | Iterations | Evidence produced |
| --- | --- | --- | --- | --- | --- | --- |
| Simple | Internal tools, prototypes, docs, low-risk services | Intake, implement, test, PR | Merge approval from tier 2 only | High: auto-merge for tiers 0 and 1 | Optional; continuous flow by default | PR links and test reports |
| Standard (complex) | Product teams, multi-service features | Intake, spec, design, plan, parallel implementation, verify, review, release, post-deploy check | Spec (tier 2 and up), design for new services or schemas, merge (tier 2 and up) | Medium: set by risk tier | Timeboxed iterations with planning and review | Spec, design note, test and review reports, release notes |
| Regulated | Medical, financial, safety-critical or audited systems | Standard stages plus risk analysis, verification and validation, release sign-off | Every stage boundary; separation of duties (author is never approver); signed approvals | Low: agents draft, people approve every merge and release | Mandatory; scope frozen at start, changes through change control | Traceability matrix, signed approval records, immutable audit pack per release |
| Custom | Anything the others do not fit | Inherits a base template and overrides stages, gates, agents or budgets | As configured, never below the mandatory floor for the project's risk class | As configured | As configured | As configured |

### Example workflow definition

An illustrative definition for a regulated project; values are examples, not recommendations.

```yaml
workflow: regulated
version: 3.2.0
extends: standard@4
project: payments-core
iterations:
  mode: timeboxed          # timeboxed | scope-boxed | continuous
  length: 2w
  scope_change: change-control
stages:
  - id: spec
    agent: analyst
    outputs: [specification, acceptance-criteria]
    gate: { type: human, approvers: [product-owner], signature: true }
  - id: risk-analysis
    agent: security
    outputs: [risk-assessment]
    gate: { type: human, approvers: [qa-lead] }
  - id: implement
    agent: coder
    parallel: true
    max_review_rounds: 3
  - id: verify
    agents: [tester, reviewer, security]
    exit: { coverage_min: 0.85, high_findings: 0 }
  - id: merge
    gate: { type: human, approvers: [code-owner], separation_of_duties: true }
  - id: release
    agent: release
    gate: { type: human, approvers: [release-manager, qa-lead], signature: true }
```

### Template rules

- Templates carry semantic versions; a project pins one and upgrades explicitly.
- Running workflows keep the version they started with; only new work items and iterations pick up a new version.
- A custom template can add stages and gates freely, but cannot remove a gate the policy engine marks mandatory for the project's risk class, such as human merge approval on tier 3 paths.
- Every new template version is replayed against sample work items in the eval harness before it is published, the same path as SD-6.
- A project switches template only between iterations, never in the middle of one.

### Iterations and requirements

Requirements state what the product must do and outlive any single iteration; iterations are the increments that deliver them; work items connect the two.

- **Requirement**: a versioned, prioritised need at epic, feature or story level, with acceptance criteria. It can take several iterations and moves through proposed, approved, planned, in progress, partially delivered, delivered and verified.
- **Iteration**: a timeboxed or scope-boxed increment with a goal, a committed set of requirements, a capacity (review time from people and agent budget) and exit criteria.
- **Traceability**: each work item implements one requirement or a slice of one. Change sets, tests and deployments inherit that link, giving the chain requirement, acceptance criteria, work items, change sets, tests, deployment.

An iteration runs in four steps:

1. **Plan.** The Planner agent proposes the scope from the prioritised backlog, dependencies and capacity, and splits each requirement into work items. The workflow definition decides whether a person must approve the scope.
2. **Execute.** Work items run through the project's workflow. Changes merge behind feature flags, so an unfinished requirement never blocks the increment.
3. **Review.** The factory generates an iteration report: requirements delivered or partially delivered, acceptance criteria covered by passing tests, open findings and cost.
4. **Close.** Unfinished work carries over or returns to the backlog. Requirement changes found in review become new requirement versions for a later iteration.

A requirement change during an iteration triggers impact analysis by the Analyst agent (affected work items and tests). The Standard template accepts it with the product owner's approval; the Regulated template routes it through a change-control gate.

```mermaid
stateDiagram-v2
    [*] --> Planned
    Planned --> Active : scope approved
    Active --> Active : change accepted
    Active --> InReview : timebox ends or scope done
    InReview --> Active : gaps found, scope-boxed only
    InReview --> Closed : increment accepted
    Closed --> [*]
```

## Agent roles and collaboration model

Use a small set of narrow, specialised agents coordinated by the orchestrator, rather than one general agent or a free-form agent swarm. Narrow roles keep prompts short, tool scopes tight and evals meaningful.

| Agent | Responsibility | Consumes | Produces | Typical tools | Default autonomy |
| --- | --- | --- | --- | --- | --- |
| Intake / Analyst | Clarify the intent, ask questions, write the spec and acceptance criteria | Intent, related issues, product docs | Specification, risk classification | Issue tracker read, knowledge search | Draft; human approves spec for tier 2 and 3 |
| Planner | Break the spec into ordered tasks with dependencies and estimates | Spec, code index | Plan (task DAG) | Code search, dependency graph | Auto |
| Architect | Propose design, check against ADRs and standards, flag cross-service impact | Spec, plan, ADRs | Design note, ADR draft | Code search, knowledge base | Human review for new services or schema changes |
| Coder | Implement one task in the sandbox | Task, context pack | Change set (diff + notes) | File edit, shell in sandbox, build | Auto inside sandbox |
| Tester | Write and run tests from acceptance criteria; analyse failures | Spec, change set | Tests, test report, coverage delta | Test runners, coverage tools | Auto |
| Reviewer | Review the diff for correctness, readability, conventions and spec fit | Change set, spec, standards | Review findings, verdict | Diff view, code search, linters | Auto; never the only approver above tier 1 |
| Security | SAST, secret scan, dependency and licence checks; threat-model sensitive changes | Change set, SBOM | Security findings | SAST, SCA, secret scanners | Blocking on high-severity findings |
| Release | Prepare PR, changelog, release notes, rollout plan and feature flags | Approved change set | Pull request, release notes | SCM, CI/CD, flag service | Merge only when policy allows |
| SRE / Verifier | Watch post-deploy signals, triage incidents, propose rollback or hotfix | Deployment, telemetry, runbooks | Verification report, incident analysis | Observability read, runbook actions | Read-only by default; actions per approved runbook |

### Collaboration patterns

- **Orchestrator-workers (default).** The orchestrator owns the plan and dispatches tasks; agents never call each other directly. This keeps control flow inspectable and replayable.
- **Generator-critic loops.** Coder and Reviewer (or Coder and Tester) iterate on a change set with a bounded number of rounds, then escalate to a human.
- **Parallel fan-out.** Independent tasks from the plan run in separate sandboxes; a merge step reconciles the change sets.
- **Artifact handoff.** Each agent reads and writes typed artifacts validated against schemas. Chat transcripts are kept for audit but are not the interface between agents.
- **Escalation.** Any agent can raise a clarification request that pauses the workflow and routes a question to the work item owner.

## Main use cases

Sixteen use cases cover the factory: six delivery flows run by agents, and ten planning, supervision or platform flows run by people.

### Actors

| Actor | Type | Goals |
| --- | --- | --- |
| Requester (product owner, developer) | Human | Get a feature, fix or improvement delivered with minimal hand-holding |
| Reviewer / tech lead | Human | Approve specs, designs and high-risk changes; keep quality bar |
| SRE on call | Human | Resolve incidents fast; approve runbook actions |
| Security and compliance officer | Human | Enforce policy; audit provenance of changes |
| Platform engineer | Human | Configure agents, policies, budgets; roll out new agent versions safely |
| SCM, CI/CD, issue tracker, monitoring | System | Emit events that start flows; execute builds and deploys |
| Agents | System | Execute tasks within their role and budget |

### Use case catalogue

| ID | Use case | Primary actor | Trigger | Outcome | Typical risk tier |
| --- | --- | --- | --- | --- | --- |
| UC-01 | Deliver a feature from intent to production | Requester | Issue labelled for the factory, or portal request | Spec, PR, tests, deployed behind a flag | 1 to 3 |
| UC-02 | Fix a reported bug | Requester | Bug issue with reproduction | Failing test reproducing the bug, fix PR | 1 to 2 |
| UC-03 | Self-heal a failing build | CI/CD system | Pipeline failure on main or a PR | Fix PR or diagnosis comment | 0 to 1 |
| UC-04 | Review a human-authored pull request | Developer | PR opened | Review comments, risk summary, suggested tests | 0 |
| UC-05 | Run a fleet-wide maintenance campaign (CVE fix, dependency upgrade, API migration) | Platform engineer | CVE advisory or campaign definition | One PR per affected repo, tracked to completion | 1 to 2 |
| UC-06 | Respond to a production incident | Monitoring system / SRE | Alert fires | Triage report, rollback or hotfix proposal | 2 to 3 |
| UC-07 | Raise test coverage of a module | Tech lead | Scheduled or on request | Test-only PRs | 0 |
| UC-08 | Modernise legacy code (framework or language migration) | Tech lead | Migration plan approved | Incremental migration PRs with equivalence tests | 2 |
| UC-09 | Approve or reject at a gate | Reviewer | Gate opened by policy | Decision recorded; workflow resumes or loops | n/a |
| UC-10 | Configure agents, policies and budgets | Platform engineer | Change to config repo | New registry or policy version active | n/a |
| UC-11 | Evaluate and roll out a new agent or model version | Platform engineer | New prompt, model or tool version | Eval report; canary then full rollout, or rejection | n/a |
| UC-12 | Audit the provenance of a change | Compliance officer | Audit request | Trace from merged commit to intent, runs, prompts, approvals | n/a |
| UC-13 | Set up a project with a workflow template | Tech lead | New project, or a change of process | Workflow definition pinned to a template version, with approvers and budgets | n/a |
| UC-14 | Create or change a custom workflow template | Platform engineer | A team needs stages or gates the catalogue lacks | New template version, evaluated and published | n/a |
| UC-15 | Plan an iteration from requirements | Product owner | Iteration start | Committed requirements split into work items, capacity checked | n/a |
| UC-16 | Review and close an iteration | Product owner, tech lead | Timebox ends or scope done | Iteration report with requirement coverage; carry-over decided | n/a |

UC-01 is the reference flow: UC-02, UC-07 and UC-08 are variants of it with a different first step. UC-03, UC-05 and UC-06 add system triggers and fan-out, so they get their own sequences below.

## Sequence diagrams

Eight sequences cover the main flows: the reference delivery flow, the runtime path of a single tool call, four triggered flows, and two project-level flows for workflows and iterations. All of them run as orchestrator workflows, so every arrow into the orchestrator is a persisted event.

### SD-1 Deliver a feature from intent (UC-01)

```mermaid
sequenceDiagram
    autonumber
    actor R as Requester
    participant IT as Issue tracker
    participant IN as Intake service
    participant OR as Orchestrator
    participant PG as Policy and gates
    participant AN as Analyst agent
    participant PL as Planner agent
    participant CO as Coder agent
    participant SB as Sandbox
    participant TE as Tester agent
    participant RV as Reviewer and Security agents
    participant SCM as Git and CI
    actor TL as Tech lead

    R->>IT: Create issue with factory label
    IT-->>IN: Webhook issue created
    IN->>IN: Deduplicate, classify type and risk tier
    IN->>OR: Start WorkItem workflow
    OR->>AN: Task write spec
    AN->>IT: Ask clarifying questions if needed
    R-->>AN: Answers
    AN-->>OR: Specification and acceptance criteria
    OR->>PG: Evaluate gate spec-approved
    alt Tier 2 or 3
        PG->>TL: Request spec approval
        TL-->>PG: Approve
    end
    PG-->>OR: Gate passed
    OR->>PL: Task plan
    PL-->>OR: Plan as task DAG
    loop Each task, in parallel where independent
        OR->>SB: Provision sandbox with repo, toolchain, scoped creds
        OR->>CO: Task and context pack
        CO->>SB: Edit files, build, run tests
        CO-->>OR: Change set
        OR->>TE: Generate tests from acceptance criteria
        TE->>SB: Run test suite
        TE-->>OR: Test report
    end
    OR->>RV: Review combined change set
    RV-->>OR: Findings and verdict
    opt Changes requested, max N rounds
        OR->>CO: Fix findings
        CO-->>OR: Updated change set
    end
    OR->>SCM: Open PR linking spec, plan and reports
    SCM-->>OR: CI green
    OR->>PG: Evaluate gate merge
    alt Tier 0 or 1
        PG-->>OR: Auto-merge allowed
    else Tier 2 or 3
        PG->>TL: Request PR approval
        TL-->>PG: Approve
        PG-->>OR: Gate passed
    end
    OR->>SCM: Merge and deploy behind feature flag
    SCM-->>OR: Deployment completed
    OR->>IT: Update issue with PR and release notes
```

The orchestrator never lets an agent merge: merging is a workflow step that runs only after the policy engine passes the merge gate.

### SD-2 Runtime path of one model and tool call

```mermaid
sequenceDiagram
    autonumber
    participant AG as Agent worker
    participant LG as LLM gateway
    participant BQ as Budget service
    participant M as Model provider
    participant TG as Tool gateway MCP
    participant PE as Policy engine
    participant T as MCP tool server
    participant EL as Event log

    AG->>LG: Completion request with context pack and tool schemas
    LG->>BQ: Check remaining run budget
    BQ-->>LG: OK
    LG->>LG: Redact secrets and PII, select model
    LG->>M: Model call
    M-->>LG: Tool use request
    LG->>EL: Usage event with tokens and cost
    LG-->>AG: Tool use request
    AG->>TG: Invoke tool with run token
    TG->>PE: Is this role allowed this tool, arguments and scope?
    alt Denied
        PE-->>TG: Deny with reason
        TG-->>AG: Structured error, agent adapts or escalates
    else Allowed
        PE-->>TG: Allow
        TG->>T: Execute with idempotency key
        T-->>TG: Result
        TG->>TG: Sanitise and tag output as untrusted content
        TG-->>AG: Result
    end
    TG->>EL: ToolInvoked event
```

Tool output is tagged as untrusted so the context service can fence it off from instructions, which is the main defence against prompt injection from repository content or tickets.

### SD-3 Self-heal a failing build (UC-03)

```mermaid
sequenceDiagram
    autonumber
    participant CI as CI/CD
    participant OR as Orchestrator
    participant TR as Tester agent triage
    participant CO as Coder agent
    participant SB as Sandbox
    participant PG as Policy and gates
    participant SCM as Git
    actor DEV as Commit author

    CI-->>OR: PipelineFailed event with logs and commit
    OR->>OR: Deduplicate against open heal runs
    OR->>TR: Classify failure
    TR-->>OR: Flaky test, code defect, infra or dependency
    alt Infra or flaky test
        OR->>CI: Retry job, quarantine flaky test, open ticket
    else Code or dependency defect
        OR->>SB: Provision sandbox at failing commit
        OR->>CO: Reproduce and fix
        CO->>SB: Reproduce, patch, rerun failing steps
        CO-->>OR: Fix change set and root-cause note
        OR->>PG: Evaluate merge gate
        PG-->>OR: Tier 1, auto-merge after green
        OR->>SCM: Open fix PR and tag author
        SCM-->>OR: CI green
        OR->>SCM: Merge
    end
    OR->>DEV: Notify with diagnosis and outcome
    opt No fix within budget
        OR->>DEV: Escalate with reproduction steps and hypotheses
    end
```

Classification first keeps cost down: most red builds need a retry or a ticket, not a coding agent.

### SD-4 Fleet-wide maintenance campaign (UC-05)

```mermaid
sequenceDiagram
    autonumber
    actor PEng as Platform engineer
    participant CM as Campaign workflow
    participant IDX as Code index
    participant PL as Planner agent
    participant W as Coder agents in parallel
    participant SCM as Git and CI
    participant PG as Policy and gates
    actor OW as Repo owners

    PEng->>CM: Define campaign with advisory, target version, recipe, budget
    CM->>IDX: Find affected repos and call sites
    IDX-->>CM: Affected repo list
    CM->>PL: Group repos into waves by risk and ownership
    PL-->>CM: Wave plan
    loop Each wave
        loop Each repo in the wave, in parallel
            CM->>W: Apply recipe and adapt code
            W-->>CM: Change set and test report
            CM->>SCM: Open PR
        end
        SCM-->>CM: CI results
        CM->>PG: Evaluate merge gate per PR
        PG->>OW: Request approval where the tier requires it
        OW-->>PG: Approve or comment
        CM->>CM: Retry failures, pause wave if failure rate passes threshold
    end
    CM-->>PEng: Campaign status with merged, pending and blocked PRs
```

Deterministic codemods (OpenRewrite, jscodeshift and similar) do the mechanical part; agents handle the repo-specific adaptations the recipe cannot.

### SD-5 Respond to a production incident (UC-06)

```mermaid
sequenceDiagram
    autonumber
    participant MON as Monitoring
    participant OR as Orchestrator
    participant SA as SRE agent
    participant OBS as Observability
    participant DH as Deploy history
    actor ONC as SRE on call
    participant CO as Coder agent
    participant CD as CI/CD

    MON-->>OR: Alert fired for SLO breach
    OR->>SA: Triage incident
    SA->>OBS: Query logs, metrics, traces
    SA->>DH: List recent deploys and diffs
    SA-->>OR: Ranked hypotheses, suspect change, runbook match
    OR->>ONC: Page with triage summary and proposed action
    alt Recent deploy is the likely cause
        ONC-->>OR: Approve rollback
        OR->>CD: Roll back via runbook action
    else Code defect needs a hotfix
        ONC-->>OR: Approve hotfix track
        OR->>CO: Write fix and regression test
        CO-->>OR: Hotfix change set
        OR->>ONC: Request PR approval, tier 3
        ONC-->>OR: Approve
        OR->>CD: Expedited deploy
    end
    CD-->>OR: Deployed
    OR->>SA: Verify recovery
    SA->>OBS: Check SLO signals
    SA-->>OR: Recovered
    OR->>ONC: Draft postmortem timeline
```

The SRE agent is read-only; every production action is a runbook step that a human approves.

### SD-6 Evaluate and roll out a new agent version (UC-11)

```mermaid
sequenceDiagram
    autonumber
    actor PEng as Platform engineer
    participant CR as Config repo
    participant EV as Eval harness
    participant REG as Agent registry
    participant OR as Orchestrator
    participant OBS as Observability

    PEng->>CR: PR with new prompt, model or tool version
    CR-->>EV: Trigger regression suite
    EV->>EV: Replay golden tasks in sandboxes
    EV-->>CR: Scores vs baseline for pass rate, cost, latency, safety
    alt Below baseline
        CR-->>PEng: Block merge with eval report
    else At or above baseline
        PEng->>CR: Merge
        CR-->>REG: Register version as canary
        REG->>OR: Route a small share of tier 0 and 1 work to canary
        OR->>OBS: Emit outcome metrics per agent version
        OBS-->>REG: Canary acceptance rate, rework, cost
        REG->>REG: Promote or roll back
    end
```

The factory ships its own agents the way it ships services: tested, canaried and reversible.

### SD-7 Set up a project with a workflow template (UC-13, UC-14)

```mermaid
sequenceDiagram
    autonumber
    actor TL as Tech lead
    participant PT as Portal
    participant WC as Workflow catalogue
    participant PE as Policy engine
    participant EV as Eval harness
    participant OR as Orchestrator

    TL->>PT: Create project, choose risk class
    PT->>WC: List templates allowed for that risk class
    WC-->>PT: Simple, Standard, Regulated and custom templates
    TL->>PT: Pick template, set repos, approvers, budgets, iteration mode
    PT->>PE: Validate overrides against mandatory gates
    alt Override removes a mandatory gate
        PE-->>PT: Reject with reason
        PT-->>TL: Show violation
    else Valid
        PE-->>PT: OK
        opt Custom template or new template version
            PT->>EV: Replay sample work items on the new definition
            EV-->>PT: Eval report
            TL->>PT: Approve publication
        end
        PT->>WC: Save WorkflowDefinition pinned to template version
        WC->>OR: Register compiled workflow for new work items and iterations
        WC-->>TL: Project ready
    end
```

The policy engine enforces a floor per risk class, so a custom template can make a process stricter but never weaker than its class allows.

### SD-8 Plan, run and close an iteration (UC-15, UC-16)

```mermaid
sequenceDiagram
    autonumber
    actor PO as Product owner
    participant RQ as Requirements service
    participant OR as Orchestrator
    participant PL as Planner agent
    participant AN as Analyst agent
    participant PG as Policy and gates
    participant WF as Work item workflows

    PO->>OR: Start iteration planning with goal
    OR->>RQ: Load prioritised requirements and carry-over
    OR->>PL: Propose scope for goal and capacity
    PL-->>OR: Requirements to commit, split into work items
    OR->>PG: Evaluate scope gate from workflow definition
    alt Template requires scope approval
        PG->>PO: Request approval
        PO-->>PG: Approve or adjust scope
    end
    PG-->>OR: Iteration active
    loop Each committed work item
        OR->>WF: Run project workflow
        WF-->>OR: Merged behind flag, linked to requirement
    end
    opt Requirement change during the iteration
        PO->>RQ: Submit new requirement version
        RQ->>AN: Impact analysis on work items and tests
        AN-->>OR: Affected items and effort
        OR->>PG: Change gate defined by the template
        PG-->>OR: Accept into iteration or defer to backlog
    end
    OR->>RQ: Build report on acceptance-criteria coverage, findings, cost
    RQ-->>PO: Iteration report
    PO->>OR: Accept increment
    OR->>RQ: Update requirement status, return unfinished work to backlog
```

Because every work item carries its requirement link, the iteration report and the traceability matrix are generated, not written by hand.

## Development perspective

Build the factory as a modular monorepo of a few services around a durable workflow engine, with agents as plug-in workers. Most engineering effort goes into the orchestrator workflows, the gateways, the sandbox and the eval harness, not the prompts.

### Suggested repository layout

```
asf/
  domain/                 # entities, value objects, domain events (no I/O)
  control-plane/
    intake/               # intent normalisation, classification, spec drafting
    orchestrator/         # workflow definitions: delivery, heal, campaign, incident
    policy/               # policy adapters + policies-as-code (Rego/Cedar)
    registry/             # agent definitions, versions, rollout state
    budget/
  agents/
    sdk/                  # base agent loop, artifact I/O, schemas, tracing
    analyst/ planner/ architect/ coder/ tester/ reviewer/ security/ release/ sre/
      prompt/             # versioned prompts and few-shot examples
      tools.yaml          # tool allow-list and scopes
      evals/              # golden tasks for this role
  gateways/
    llm/                  # routing, caching, redaction, metering
    tools/                # MCP proxy, authorisation, audit
  execution/
    sandbox/              # microVM or container lifecycle, egress policy
    runners/              # build/test adapters
  knowledge/
    code-index/ kb-indexer/ context/   # retrieval and context packs
  integrations/           # ports and adapters: GitHub/GitLab, Jira/Linear, CI, Slack
  evals/                  # harness, datasets, baselines, reports
  api/                    # public REST + event schemas (OpenAPI, AsyncAPI)
  deploy/                 # IaC, Helm charts, environments
```

### Key patterns

- **Hexagonal architecture.** The domain model and workflows depend on ports (SourceControl, IssueTracker, ModelProvider, ToolRuntime, Sandbox). Vendors are adapters, swappable without touching workflows.
- **Durable execution.** Each workflow step that calls a model or tool is an activity with retries, timeouts and heartbeats. A crashed worker resumes from the last completed step instead of re-running the whole task.
- **Event sourcing for runs.** Runs and work items are rebuilt from domain events. This gives audit, replay for debugging and analytics for free.
- **Transactional outbox.** State changes and their events commit together, so integrations never see a state the factory does not have.
- **Typed artifacts.** Every agent output is validated against a JSON schema before the workflow advances. Invalid output triggers a bounded repair attempt, then escalation.
- **Idempotent side effects.** Tool calls that change external state (open PR, comment, deploy) carry idempotency keys, so retries never create duplicates.
- **Context engineering as a service.** Context packs are assembled by retrieval, ranked and trimmed to a token budget per role, with untrusted content fenced off.
- **Bounded loops.** Every generator-critic loop has a maximum round count and a cost ceiling; exhaustion escalates to a human, never loops silently.

### Domain events (contract between components)

| Event | Emitted by | Consumed by |
| --- | --- | --- |
| IntentReceived | Intake | Orchestrator, analytics |
| SpecApproved | Policy and gates | Orchestrator |
| PlanCreated | Planner via orchestrator | Orchestrator, portal |
| RunStarted / RunCompleted / RunFailed | Orchestrator | Budget, observability, registry |
| ToolInvoked | Tool gateway | Audit, observability |
| ModelUsageRecorded | LLM gateway | Budget, cost analytics |
| ChangeSetProposed | Coder via orchestrator | Tester, Reviewer, Security |
| GateRequested / GateDecided | Policy and gates | Orchestrator, notifications, audit |
| PullRequestOpened / PullRequestMerged | SCM adapter | Orchestrator, issue tracker adapter |
| DeploymentCompleted | CI/CD adapter | SRE agent, orchestrator |
| BudgetExceeded | Budget service | Orchestrator (pause or stop), owner notification |
| WorkflowDefinitionPublished | Workflow catalogue | Orchestrator, policy engine, audit |
| RequirementChanged | Requirements service | Analyst agent (impact analysis), orchestrator |
| IterationPlanned / IterationStarted / IterationClosed | Orchestrator | Requirements service, portal, issue tracker adapter, analytics |

### Testing and evaluation strategy

| Layer | What is tested | How |
| --- | --- | --- |
| Domain and workflows | State transitions, gate rules, compensation | Unit tests; workflow replay tests with mocked activities |
| Adapters | SCM, tracker, CI contracts | Contract tests against sandboxes of each vendor API |
| Agent steps | Output schema, tool use, edge cases | Recorded model responses replayed deterministically |
| Agent quality | Task success on realistic work | Golden task suites from past tickets, scored on tests passing, reviewer acceptance, cost |
| Safety | Prompt injection, secret exfiltration, scope escape | Red-team suites with poisoned issues, READMEs and dependencies |
| End to end | Full UC-01 on a reference repo | Nightly run in a staging factory against a demo codebase |
| Production | Real outcomes | Shadow mode first, then canary per agent version (SD-6) |

## Cross-cutting concerns

Security and governance shape the architecture more than any agent capability: the gateways, sandbox and risk tiers exist mainly to contain them.

### Security threat model

| Threat | Example | Controls |
| --- | --- | --- |
| Prompt injection | A ticket, README or dependency instructs the agent to exfiltrate code or weaken tests | Untrusted-content fencing, tool allow-lists, policy checks on every tool call, output review agents |
| Secret exposure | Agent reads a credential and sends it to a model or a PR | Secret scanning in gateway, redaction, short-lived scoped tokens, no production secrets in sandboxes |
| Sandbox escape and lateral movement | Generated code calls internal services from the sandbox | MicroVM isolation, default-deny egress, per-run network policy |
| Supply chain | Agent adds a malicious or typosquatted package | Allowed registries, SCA and licence checks, new-dependency gate |
| Privilege escalation through workflow | Agent edits CI config or policies to auto-approve itself | Protected paths (CI, policy, infra) always tier 3; agents cannot modify the factory's own config |
| Silent quality erosion | Agents delete or weaken tests to get green | Coverage and test-diff checks, reviewer rule that flags removed assertions |

### Governance: risk tiers

| Tier | Typical changes | Required before merge |
| --- | --- | --- |
| 0 | Docs, comments, test-only, lint fixes | Green CI |
| 1 | Low-risk code: dependency patches, internal refactors, small bug fixes | Green CI, agent review and security pass |
| 2 | Business logic, public APIs, schema-compatible changes | Tier 1 plus one human approval |
| 3 | Auth, payments, data migrations, infra, CI and policy files, production hotfixes | Tier 2 plus code owner and security approval |

Tier is computed by the policy engine from paths touched, change size, service criticality and change type, and can only be raised by agents, never lowered.

### Observability and factory KPIs

- **Tracing:** one trace per work item, with spans for each run, model call, tool call and gate, linked by work item ID across services.
- **Flow metrics:** lead time from intent to deploy, time waiting at human gates, throughput per tier.
- **Quality metrics:** PR acceptance rate without changes, rework rounds per change set, escaped defects and rollbacks attributed to agent changes.
- **Efficiency metrics:** cost per merged PR, tokens per task, sandbox minutes, cache hit rate.
- **Trust metrics:** policy denials, injection detections, gate overrides.

### Cost management

Budgets are set per work item and per run at dispatch time; the LLM gateway meters every call and the budget service stops or escalates a run when it crosses its cap. Model routing sends classification and summarisation to smaller models and reserves frontier models for planning, coding and review. Prompt caching and reusing context packs across the steps of one work item cut repeated token spend.

## Risks, open questions and roadmap

The biggest risk is not agent capability but trust: if reviewers stop reading agent PRs, or the factory floods them, value collapses. The roadmap therefore earns autonomy tier by tier.

### Main risks

| Risk | Impact | Mitigation |
| --- | --- | --- |
| Review bottleneck: agents produce more PRs than humans can review | Gate queues grow, lead time worsens | WIP limits per team, risk tiers, small PRs, agent-written review summaries |
| Rubber-stamp approvals | Defects reach production | Sampled audits of approved PRs, approval-quality metrics, rotate reviewers |
| Spec quality: vague intents produce wrong software quickly | Rework, lost trust | Mandatory acceptance criteria, clarification step, spec gate for tier 2 and 3 |
| Model drift or provider changes | Silent quality regression | Pinned model versions, eval gate on every change (SD-6), multi-provider gateway |
| Cost overrun from loops and large contexts | Budget blowouts | Hard caps, bounded loops, routing to smaller models, caching |
| Codebase knowledge gaps | Plausible but non-idiomatic code | Fresh code index, ADRs and standards in context, reviewer checks against conventions |
| Compliance and IP concerns | Blocked adoption | Full provenance trail (UC-12), data residency in the LLM gateway, licence scanning |

### Phased roadmap

1. **Foundations.** Domain model, orchestrator, event log, sandbox, LLM and tool gateways, observability. Exit: a scripted workflow runs end to end on a demo repo with full traces.
2. **Assistive lane (tier 0).** PR review (UC-04), test generation (UC-07), self-heal triage (UC-03, diagnosis only). Exit: reviewer acceptance of agent comments and tests holds above an agreed bar for a month.
3. **Supervised delivery (tiers 1 and 2).** Bug fixes and small features (UC-01, UC-02) with human gates; maintenance campaigns (UC-05). Exit: rework and escaped-defect rates match human-authored changes.
4. **Autonomous lanes and incidents.** Auto-merge for tier 0 and 1, incident triage and hotfix proposals (UC-06), legacy migrations (UC-08). Exit: stable KPIs across two agent version rollouts.

### Open questions

- Which orchestrator fits existing skills and hosting: Temporal, a cloud-native workflow service, or a lighter graph framework?
- Build or buy for sandboxes and the LLM gateway?
- Which repositories and teams form the pilot, and what are their baseline metrics?
- Who owns agent prompts and evals: a central platform team, or each domain team for its own agents?
- What data may leave the network to model providers, and does that require self-hosted models for some repos?
