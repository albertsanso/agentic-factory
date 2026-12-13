# Screen guide

Use-case IDs (UC-01 to UC-16) refer to the technical overview's use case catalogue.

## Shared layout and visual language

- **Layout:** fixed left sidebar (logo "Agentic Factory · Platform console" and main navigation) beside a fluid content area with 28 px / 32 px padding. Pages are designed at 1440 px wide; on narrow screens the sidebar stacks above the content, toolbars wrap and wide tables scroll horizontally.
- **Navigation:** Dashboard, Projects, Workflows, Iterations, Work items, Agent runs, Approvals (with a count badge of waiting gates), Agents and evals. The current page is highlighted in blue.
- **Type:** Inter for UI text, JetBrains Mono for IDs, code and file paths. Page titles 28 px bold; section titles 16 px semibold; body 13–14 px.
- **Colour:** light grey background `#F6F7F9`, white cards with `#E2E8F0` borders and 12 px radius, ink `#0F172A`, secondary text `#475569`, one accent blue `#1D4ED8` for primary actions and selection.
- **Status chips:** green = done, passing or live; blue = in progress; amber = waiting on a person or a note; red = denied, failing or mandatory; purple = signed approvals and the Regulated template; grey = neutral labels.
- **Convention:** amber always means "a person needs to act", which ties the dashboard, work item and approvals screens together.

## 01 Dashboard

Files: `screens/01-dashboard.png`, `structure/01-dashboard.yaml`, `source/Main.dc.html`

**Purpose:** factory-wide health at a glance and a jumping-off point to what needs attention.

**Regions:**
1. Header: "Factory overview", scope "All projects · last 14 days", actions "Plan iteration" and "New project" (primary).
2. Five key-figure cards: lead time intent to deploy, PRs accepted without changes, waiting at human gates (amber, links to Approvals), cost per merged PR against target, escaped defects.
3. "Work items by stage": seven stage counters with bars; the two human-gate stages are amber.
4. "Active work items" table: work item, project, workflow template chip, stage chip, risk tier, cost.
5. Right column: "Needs your attention" (gates and ready items, linked) and "Active iterations" with progress bars.

**Supports:** overview of UC-01 to UC-06; entry to UC-09 (approvals) and UC-15 (iteration planning).

## 02 Project setup: workflow template

Files: `screens/02-project-setup.png`, `screens/02-project-setup--standard-selected.png`, `structure/02-project-setup.yaml`, `source/Projects.dc.html`

**Purpose:** step 2 of a 5-step wizard to set up project payments-core: choose its workflow template and risk class.

**Regions:**
1. Breadcrumb, title "Set up payments-core", step pills (Basics done, Workflow template current, then Repositories and approvers, Iterations, Review).
2. Four selectable template cards: Simple, Standard (complex), Regulated (selected by default), Custom. Each shows use, stage count, human gates, agent autonomy and iteration mode.
3. "Risk class and project settings": radio group Low / Medium / High, approver and budget fields, and a red validation message explaining that the merge gate can't be removed for risk class High.
4. Right summary panel: selected template, version selector, "What it enforces" rules, and a note that running work keeps its template version.

**Interaction:** clicking a template card selects it and updates the summary panel (see the `--standard-selected` screenshot). "Continue to workflow editor" links to screen 03.

**Supports:** UC-13 (set up a project with a workflow template).

## 03 Workflow definition editor

Files: `screens/03-workflow-editor.png`, `structure/03-workflow-editor.yaml`, `source/WorkflowEditor.dc.html`

**Purpose:** view and edit the project's workflow definition (Regulated 3.2.0, extending standard@4) and publish a new version.

**Regions:**
1. Header with chips (template version, base template, "Unpublished changes") and actions "Run eval replay" and "Publish 3.3.0".
2. "Stages": ten stage cards in order (Intake, Spec, Risk analysis, Design, Plan, Implement, Verify, Merge, Release, Post-deploy check), each with number, agent and gate chip (Auto, Human, Signed, Mandatory), plus a legend.
3. Right panel for the selected stage (Merge by default): agents, required outputs, exit criteria, gate description, "Signature required" and "Separation of duties" checkboxes, and a red note when the gate is mandatory for the risk class.
4. "Definition": YAML excerpt of the draft.
5. "Checks before publishing": schema, mandatory gates, eval replay results and a cost note.

**Interaction:** clicking a stage card selects it and fills the right panel.

**Supports:** UC-13, UC-14 (create or change a custom template), the workflow model and template rules sections of the overview.

## 04 Iteration planning

Files: `screens/04-iteration-planning.png`, `structure/04-iteration-planning.yaml`, `source/Iteration.dc.html`

**Purpose:** plan iteration 14 of payments-core from requirements, check capacity and submit the scope for approval.

**Regions:**
1. Header with status chips (Planned, timeboxed 2 weeks, dates, "Scope needs signed approval") and actions "Ask Planner to re-plan" and "Submit scope for approval".
2. Iteration goal input.
3. Capacity bars: human review time, agent budget, requirements committed and deferred.
4. Planner proposal banner explaining which requirements were deferred and why.
5. Two tables: "Backlog" (requirement, level, priority, estimate, Add button or Deferred chip) and "Committed scope" (requirement, work items, acceptance criteria, version; one row marked "Carried over").
6. "Iteration 13 report · traceability": headline figures and a per-requirement table (criteria covered, work items, PRs, tests, status).

**Supports:** UC-15 (plan an iteration), UC-16 (review and close an iteration), the iterations and requirements section of the overview.

## 05 Work item detail

Files: `screens/05-work-item-detail.png`, `structure/05-work-item-detail.yaml`, `source/WorkItem.dc.html`

**Purpose:** everything about one work item, WI-2391 "Add SEPA instant payouts", while it is in the Verifying stage.

**Regions:**
1. Breadcrumb (project / iteration / requirement), title with ID, chips (type, tier 3, template, stage), actions "Pause" and "Open PR #4821".
2. Lifecycle stepper: completed stages in green, current stage in blue, upcoming stages in grey.
3. "Specification v3": summary and four acceptance criteria, each with its test status.
4. "Plan and runs" table: tasks, agent, status, run ID (R-88123 links to screen 06), cost.
5. Right column: "Gates" (who approved and when, next gate), "Traceability" chain from requirement to deployment, "Budget" bar.

**Supports:** UC-01 (deliver a feature), sequence SD-1, traceability and UC-12 (audit provenance).

## 06 Agent run trace

Files: `screens/06-agent-run-trace.png`, `screens/06-agent-run-trace--step-5.png`, `structure/06-agent-run-trace.yaml`, `source/RunTrace.dc.html`

**Purpose:** step-by-step trace of one Coder agent run (R-88123) for debugging, audit and cost analysis.

**Regions:**
1. Header with agent version, status and sandbox chips; actions "Download trace" and "Replay run".
2. Five figure cards: duration, tokens in and out, cost against budget, tool calls (with denied count), model calls (with cache hits).
3. "Steps" list: ten steps with time offset, kind chip (Context, Model, Tool, Policy, Artifact), title and outcome.
4. Right detail panel for the selected step: facts and a code or payload block.

**Interaction:** clicking a step shows its detail. The default selection is step 7, a network call denied by policy; the `--step-5` screenshot shows a failing test run.

**Supports:** sequence SD-2 (runtime path of a model and tool call), the security threat model (prompt injection, egress control) and observability.

## 07 Approvals inbox

Files: `screens/07-approvals-inbox.png`, `structure/07-approvals-inbox.yaml`, `source/Approvals.dc.html`

**Purpose:** the human-gate inbox: review evidence and approve, sign or request changes.

**Regions:**
1. Header "Approvals" with filter buttons by gate type (All, Spec, Design, Merge, Scope, Release, Change control).
2. List of seven waiting gates: gate type, subject, waiting time, project, approval type (Signed or Human) and status chips.
3. Detail panel for the selected gate: context line, evidence checklist (Pass or Note), separation-of-duties statement, comment field, "Request changes" and "Approve and sign" buttons with a note on signing.

**Interaction:** selecting a gate in the list shows its detail. Known issue: the Approve and Request changes buttons don't yet change the state in Play mode.

**Supports:** UC-09 (approve or reject at a gate), risk tiers and separation of duties, sequences SD-1, SD-5 and SD-8.

## 08 Agents and evaluations

Files: `screens/08-agents-and-evals.png`, `structure/08-agents-and-evals.yaml`, `source/Agents.dc.html`

**Purpose:** the agent registry and the evaluation gate for rolling out new agent versions.

**Regions:**
1. Header with actions "Run eval suite" and "New agent version".
2. "Registry" table: agent, version, model tier, tool scope, autonomy, eval pass rate, cost per task, status (Live, Canary, Shadow).
3. "Canary: Coder 2.8.0": scope of the canary, baseline vs canary metrics table, "Roll back" and "Promote to 100%".
4. "Eval suites for Coder 2.8.0": golden tasks, prompt-injection red team and project regression results with bars.

**Supports:** UC-10 (configure agents), UC-11 (evaluate and roll out an agent version), sequence SD-6.

## Navigation map

| From | Link | To |
| --- | --- | --- |
| Every screen | Sidebar items | The matching screen |
| 01 Dashboard | New project | 02 |
| 01 Dashboard | Plan iteration, "Iteration 14 scope ready" | 04 |
| 01 Dashboard | WI-2391 row, View all | 05 |
| 01 Dashboard | Open approvals, approval cards | 07 |
| 01 Dashboard | "Canary ready" card | 08 |
| 02 Project setup | Continue to workflow editor | 03 |
| 04 Iteration planning | REQ-112, Submit scope for approval | 05, 07 |
| 05 Work item | Run R-88123 | 06 |
| 05 Work item | Merge approval "open" | 07 |
