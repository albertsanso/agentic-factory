# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- `PublishAgentVersionsCommand` publishes all folders at startup and refuses to start if a published version has other content. Published versions live in `agent_version` and are only added. `AgentCatalogue`, built from the folders alone, holds the rules for definitions, and workflows and suites are checked against it.
- `ReleaseRule` decides for releases and canaries. It answers a refusal with a text.
- Releases, canaries and evaluations have an API. `GET /agents` is open to requesters, and so names no repository and no setting.
- A canary knows its work items through `agent_pin.canary`. `AgentCanariesJdbc.figures` counts what the agent answers for.
- Acceptance without changes is decided by `DeliveryFigures` in work management, from facts of several contexts that `EndedChanges` collects by period. A rework round is an event, `ReworkRoundStarted`, in the audit journal; the counter on the work item starts again after a retry and cannot be used.
- A run stores when its last attempt was claimed (`claimed_at`), and not when it ended.
- In the portal the server decides what a person may do; the portal repeats no rule.

## Goals / Non-Goals

**Goals:**

- One set of rules for folder and portal versions, in one place.
- An upgrade that ships new agent versions always starts, and going back to the previous release stays possible.
- No figure that looks more certain than it is.

**Non-Goals:**

- New roles, other report types, `changes` or argument rules from the portal.
- Drafts that the factory keeps. The form is short, and publishing gives no work.
- Shadow runs, a share of work in percent, a verdict on a canary by the factory.
- Writing portal versions back to `config/agents` or Git.
- Changing workflows, runs or `dbos.application.version`.

## Decisions

### 1. A portal version is an ordinary row

`PublishAgentVersionCommand` (role, base, prompt, model, effort, tools, calls, context tokens, actor, reason) makes a `DeclaredAgent` from the base version with the changed values and lets the check of `AgentCatalogue` judge it, prices and artifact type included. That check moves into a class of its own, `AgentDefinitionCheck`, which both ways in use. Rules, `produces` and `changes` come from the base, so what workflows and suites were checked against at startup stays true.

`AgentCatalogue` stays the catalogue of the folders. The workers, gateways, pins and releases read `agent_version` and need no change.

A version equal to a published one of its role in all settings and the prompt is refused and names it. That also makes a request that is sent twice harmless. A prompt has at most 100,000 characters.

*Alternative:* write a folder and read it again. The control plane would need a writable configuration directory, and a second host or a redeployment would lose it.

### 2. Numbers from 1000 up in the last part

A version based on `1.3.0` becomes `1.3.1000`, the next one of `1.3.x` becomes `1.3.1001`. The system picks the number; the primary key refuses the second of two at once, which tries again with the next. A new folder whose last part is 1000 or more stops the start, like any wrong definition; one that was published before keeps working.

Without this, an operator would publish `1.4.0`, the next release of the factory would ship its own `1.4.0`, and the control plane would not start, with no way to repair it as published versions never change.

*Alternatives:* a suffix such as `1.3.0-2`: nicer to read, but every older release fails on parsing it, also for `GET /agents`, so there would be no going back. Letting a colliding folder lose with a warning: the version that ships would silently be missing.

The console shows "from the portal, based on 1.3.0" next to the number.

### 3. When a second person is needed

A version *widens* if no approved version of its role has all of its tools. Approved are those from folders, those that did not widen, and those that somebody approved. Pure, in `ToolScope`. Comparing with single versions and not with all tools ever used keeps two harmless halves from adding up unseen.

`agent_version.approval` is `NOT_NEEDED`, `WAITING`, `APPROVED` or `DECLINED`; the last two are final. While it is `WAITING` or `DECLINED`:

- `ReleaseRule` refuses it, for releases and canaries.
- `AgentReleases` tells quality why it cannot be evaluated. An evaluation is a run with the new tool, and once `connect-external-mcp-tools` exists such a tool reaches other systems.
- `RequestTrialCommandHandler` refuses it too, in case it was asked for before.

The second person is any other operator. The publisher may decline their own version, not approve it.

*Alternative:* the approver role `security`, as for policies. Such a person is often a requester, who sees neither prompts nor canaries, and would need rights only for this. An installation with one operator adds a tool through a folder.

Other changes need nobody else: a prompt, a model, or a higher limit cannot reach anything new, and the evaluation, the reason and the budgets hold them.

### 4. What the registry table shows

`GET /agent-versions` returns the released version of each role and a running canary.

| Column | Source |
| --- | --- |
| Model, effort, tools, changes kept | `agent_version` |
| Score | latest complete evaluation, over all suites: graded trials passed, of how many, when. `AgentEvaluations` gets `score(role, version)`, answered by quality |
| Cost per work item | the counting rule of the canary figures, by role and version, for runs of the last 30 days; a lower bound if a call had no price |
| State | released, or canary with its repositories |

The query behind `AgentCanaries.figures` is generalised to a set of pins, so that "counted run" has one definition. Trials have no pin and are left out. The Iteration Planner works without a work item and has no cost here, with that reason.

The mockup has "Autonomy" as text per agent. Nothing in the factory holds it: gates follow from the workflow and the policy, not from the agent. The console shows "keeps its changes" or "reports only".

### 5. The comparison of a canary

`GET /agents/{role}/canaries/{id}/comparison`, in agent execution, which has the pins:

- **Canary side:** the work items with its pin.
- **Baseline side:** the work items whose pin of the role has the version that was released when the canary started, in the same repositories, whose first run of the role was requested within 90 days before the start.

The same repositories before, not other repositories at the same time: repositories differ far more in difficulty than one quarter does from the next. And within the canary's repositories no new work gets the released version while it runs.

Only work items that ended count, for every figure: done, or their pull request closed. Open work would lower the rework rounds and cost of the canary side alone. The number of open ones is shown.

| Figure | Definition |
| --- | --- |
| Accepted without changes | `DeliveryFigures`, unchanged; unknown ones left out and counted |
| Rework rounds | `ReworkRoundStarted` entries of the work item, whatever the cause, on average |
| Cost | counted runs of the role, per work item |
| Run time | from the last claim to the end of the counted runs of the role, per work item |

For the first two, work management offers `WorkOutcomes.of(workItemIds)` in its `api`. It asks `EndedChanges` by ID instead of by period, and governance through `WorkHistory`, which gets the lookups by ID. Each context is asked once.

A new column `run.ended_at` holds the end. Runs from before are left out of the run time and counted.

The factory names no winner. Telling a 10-point difference in acceptance from chance takes about 300 work items per version, and canaries have tens. Below `minWorkItems` of the canary on either side the answer says `tooFew`; above it, the page says that small differences can be chance. No colours for better and worse.

### 6. What needs an operator

`GET /agent-decisions` returns canaries that are ready (running, with `minWorkItems` or more), canaries that fell back in the last 7 days unless a later canary or release of the role followed, and versions waiting for approval that the caller did not publish. Each has the time since when it waits: for a ready canary that is when the sweep first saw it with enough work items, stored as `agent_canary.ready_at`.

*Needs you* of the dashboard takes it as a fourth source, for operators only. It is not part of `GET /overview`, which belongs to work management and to every role.

### 7. The API

| Request | Who | Answer |
| --- | --- | --- |
| `GET /agent-versions` | operator, auditor | the table of decision 4 |
| `GET /agents/{role}` | operator, auditor | all versions with settings, origin, publisher, approval and score; what the caller may do with each and why not; the models, efforts and tools to choose from; 404 |
| `GET /agents/{role}/versions/{version}` | operator, auditor | the version with its prompt |
| `POST /agent-version-checks` | operator | number, changed settings, additional tools, problems; stores nothing |
| `POST /agents/{role}/versions` | operator | 201, 400 with the problem, 404 for an unknown base, 409 if equal to a published one |
| `POST /agents/{role}/versions/{version}/approve`, `/decline {reason}` | operator | 204, 400, 404, 409 |
| `GET /agents/{role}/canaries/{id}/comparison` | operator, auditor | decision 5 |
| `GET /agent-decisions` | operator | decision 6 |

`GET /agents` stays as it is for requesters, and shows no version that waits or was declined as one to use: each version gets `approval`. What the caller may do comes from `ReleaseRule` itself, so that a button and the answer to it cannot disagree. The existing requests for evaluations, canaries and releases stay.

Events `AgentVersionPublished` (role, version, base, names of the changed settings, whether it waits, actor), `AgentVersionApproved` and `AgentVersionDeclined`, each with a journal entry. Prompt and reasons stay out of events. The difference itself is not stored: both versions never change, so it can always be computed.

### 8. The portal

- `/agents`: the table, and the running canaries with their comparison.
- `/agents/:role`: versions, evaluations, releases and canaries of a role, with the actions.
- `/agents/:role/new?from=<version>`: the form. Before publishing it shows the difference, the number and whether a second person is needed, from `POST /agent-version-checks`.
- `/agents/:role/compare?from=&to=`: two versions.

The entry *Agents* in the navigation is for operators and auditors. Prompts go through `Untrusted`. The difference of two prompts is computed in the portal by line, in a small pure function: `diff/patch.ts` reads patches of Git and does not make any, and a dependency for this is not worth it. The prompt stays in the form when publishing is refused, and the page asks before it is left with changes.

## Risks / Trade-offs

- [Portal versions are in no repository, so a lost database loses them] → The README says so, and says how to make a folder out of `GET /agents/{role}/versions/{version}`. Backups of the database cover them.
- [A prompt reaches production without a review] → Publishing gives no work. A release needs a passed evaluation or, for roles without a suite, a reason; both are recorded with the name. Most roles have no suite, so the console names that before a release.
- [The baseline is older than the canary: the repository or the requests may have changed] → Both periods are shown.
- [Work that ended early is the easy work, which flatters a young canary] → The number of open work items is next to the figures, and `tooFew` covers the first days.
- [Rework rounds count for all roles of a work item, not only that of the canary] → As in the canary itself; the page says so.
- [A number such as 1.3.1000 is higher than a later 1.3.1 of the factory] → Order matters only for the first release of a role, which looks at folders only.

## Migration Plan

Replace the control plane only. `V23__agent_console.sql` adds to `agent_version` the nullable `base_version`, `published_by`, `publish_reason`, `decided_by`, `decided_at` and `decline_reason`, and `approval` with the default `NOT_NEEDED`. `V24__run_ended_at.sql`, which comes with the comparison, adds `run.ended_at` and `agent_canary.ready_at`, both nullable. Existing rows count as from folders.

To go back, deploy the old release. It reads portal versions like any other and work continues with them. It does not know approval, so decline versions that wait before, and do not release declined ones.
