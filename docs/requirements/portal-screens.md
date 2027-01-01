# Portal screens: from mockups to changes

Dec 13, 2026 · Analysis of the [UI mockups](initial/mockups/SCREENS.md)

The mockups show eight screens of a web console. This document says which OpenSpec change delivers each part, where the mockups contradict themselves or the [technical overview](initial/technical-overview.md), and what they leave out. The requirements themselves are in the specs of the changes.

A screen belongs to the change that delivers its content, if that change comes no earlier than the portal (roadmap phase 3). Otherwise the screen has its own change.

## Which change delivers what

| Screen | Delivered by | Needs data from |
| --- | --- | --- |
| Navigation, lists of work items | `add-web-portal` | `authenticate-services` |
| 01 Dashboard | `add-factory-dashboard` | Exists today in the portal and the API; see the table after the next one |
| 02 Project setup | `set-up-projects` | `configure-workflows`, `manage-policies-as-code`, `add-run-budgets` |
| 03 Workflow editor | `edit-workflow-definitions` (new) | `set-up-projects`, `evaluate-agents` (replay); exit criteria from `add-review-agents` |
| 04 Iteration planning | `plan-iterations` | `specify-intents`, `run-tasks-in-parallel` (Planner) |
| 05 Work item | `add-web-portal` | See the next table |
| 06 Run trace | `trace-agent-runs`, exists today in the portal and the API, with a list of runs over all work (`/runs`) | `record-audit-trail`, `add-run-budgets` |
| 07 Approvals | `add-web-portal` | `add-risk-gates`; evidence from `add-review-agents` and `deliver-pull-requests` |
| 08 Agents and evaluations | `add-agent-console`, exists today in the portal and the API | `add-agent-registry`, `evaluate-agents`, `release-agents-gradually` (canary), `meter-model-usage` |
| Release stage, sign-off and audit pack (02, 03, 05, 07) | `sign-off-releases` (new) | `deliver-pull-requests`, `record-audit-trail`, `plan-iterations` |

The work item screen fills up as other changes arrive. Until then the portal leaves out parts whose change has not arrived, and says that data is missing where a work item could have it:

| Part | Change |
| --- | --- |
| Position in the workflow, blocked reason, runs | Exists today in the portal and the API, with a list of work items; a list of runs over all work, with their traces, for operators and auditors, from `trace-agent-runs` |
| Pause and resume, answer, retry and cancel | Exists today in the portal and the API |
| Gates, risk tier | Exists today in the portal and the API, from `add-risk-gates`; gates about a specification from `specify-intents` |
| Specification and acceptance criteria | Exists today in the portal and the API (`GET /work-items/{id}/specifications`), from `specify-intents`, with the tests that cover each criterion according to the Tester |
| Tasks | Exists today in the portal and the API (`GET /work-items/{id}/tasks`), from `run-tasks-in-parallel`, for work whose workflow has a plan; nobody edits or approves a plan |
| Cost and budget | Exists today in the portal and the API, from `meter-model-usage` and `add-run-budgets`; changing a budget needs the API |
| Pull request: number, link and status | Exists today in the portal and the API (`GET /work-items/{id}/pull-request`), from `deliver-pull-requests` |
| CI, reviews and merge of the pull request | Exists today in the portal and the API (`GET /work-items/{id}/pull-request`: status, head, merge commit, last check and the feedback returned), from `follow-pull-requests` |
| Requirement and iteration | Exists today in the portal and the API, from `plan-iterations`: backlog, requirements, iterations with scope, capacity, changes and report. A requirement is *Delivered* when its work is merged and tests cover its criteria, and *In production* (`DEPLOYED`) once that work is deployed, from `sign-off-releases`. *Verified* waits for `respond-to-incidents`, as somebody has to look at production |
| Deployment | Exists today in the portal and the API, from `sign-off-releases`: of releases, work items and requirements, read from GitHub or reported by a pipeline |
| Check after the deployment | `respond-to-incidents` |

The dashboard exists today in the portal and the API (`GET /overview`, `GET /delivery-figures`), from `add-factory-dashboard`. What it leaves out waits for other changes:

| Part of the dashboard | Change |
| --- | --- |
| Lead time, pull requests accepted without changes, cost per merged pull request, each compared with the period before and with its work items | Exists today. Lead time ends with the merge; the time to the deployment comes with `sign-off-releases`. Cost has no target yet |
| Work by stage, newest open work, what needs the user, active iterations | Exists today; ready items of iterations stay on the page of the iteration |
| Escaped defects | `respond-to-incidents` |
| Campaigns | Exists today, for operators and auditors, from `run-maintenance-campaigns`: running and stopped ones on the dashboard, and stopped ones among what needs an operator |
| Canaries and agent versions among the things to act on | Exists today, for operators (`GET /agent-decisions`), from `add-agent-console` |

## Contradictions

The specs follow the third column. Rows marked **open** are also open questions in the proposal of the change.

| Where | Contradiction | Assumed in the specs |
| --- | --- | --- |
| 02, 03, 05 | The Regulated template has 12 stages on its card, 10 in the editor and 9 in the work item, where Design is missing | Decided (`sign-off-releases`): `regulated@1.0.0` has six stages. *Merge*, *Release* and *Intake* are no stages here, as a merge is the end of delivery, by a person or, for low-risk changes of a project that allows it, by the factory, a release has many work items and the intent is the intake; design and risk analysis can come with a later version |
| 02, 03 | The card promises a signature at every stage; the editor has 3 signed gates, 2 unsigned ones and 5 automatic stages | Decided (`sign-off-releases`): what a person approves is signed (scope, specification, change, release); the other stages are automatic and have checks |
| 07, overview | At tier 3 the overview asks for a code owner and security; one code owner approves here | Decided: a code owner at tier 2, a code owner and security at tier 3, each another person. The shipped `simple@1.1.0` says so |
| 03 | The editor publishes a version that a person numbers, such as 3.3.0 | Decided (`edit-workflow-definitions`): the factory numbers portal versions from 1000 on, so that no file of a later release has the same number |
| 03 | A definition inherits from another one (`extends`) | Decided: a draft is a copy, and there is no inheritance |
| 03 | The editor runs sample work before publishing | Decided: the effect is computed from the definition and from recent work; no agent runs |
| 03, 07 | Separation of duties is a setting per gate and off for the Standard template at tier 2; the existing spec always enforces it | Decided: always on for a change. The requester cannot decide, and each role needs another person. The one exception is the specification of their own intent, which only the requester decides |
| 08, overview | The overview lets the registry promote a canary; the screen has a button | Decided: people promote (`evaluate-agents`), falling back is automatic (`release-agents-gradually`) |
| 03, 08, overview | Workflows and agents are configuration that is reviewed like code; the screens publish with a button | Decided: the portal publishes directly. Agent versions still need an evaluation before they get work, or a recorded reason if their role has no suite |
| 08 | Each agent has an autonomy, as text; no setting of an agent holds it, as gates follow from the workflow and the policy | Decided: the console shows whether the changes of the agent are kept or only its report |
| 08 | The canary gets 10% of the work of tiers 0 and 1, and is compared with the version in use at the same time | Decided: it gets the work of chosen repositories (`release-agents-gradually`), and is compared with earlier work in the same ones |
| 01, 05, 07 | WI-2391 has waited three hours for its merge approval while it is still being verified and a test run is in progress | A gate opens only when its stage is reached |
| 04, 05, 07 | WI-2391 and WI-2394 are being worked on, although iteration 14 is not approved and REQ-124 is still in the backlog | Work starts when its iteration does, if the template requires iterations |
| 07 | Gates are filtered by kind and some are signed; a gate approves a specification or a change, and nothing is signed | Decided: the list marks what is about a specification and has no filter, as only the requester sees those, and there is no mention of signatures until `sign-off-releases` |
| 01, 07 | 7 is both the number of all waiting gates and of those assigned to the user | Two different numbers |
| 07 | The merge can be approved while an acceptance criterion has pending tests | Allowed: a criterion that no test covers needs attention in the evidence and holds nothing; the release waits |
| 06 | 10 steps are listed, but 34 tool calls and 19 model calls are counted | All steps are listed |
| 06 | A step names the file that was read, and the first denied step is open at once | A list of steps has no content, so it names the tool alone; nothing is open at first, as opening a step is recorded |

## What the mockups leave out

| Missing | Covered by |
| --- | --- |
| Blocked work: not among the stages, no reason, no way to answer or retry. It is the most common case that needs a person today | The API answers and retries; showing it is `add-web-portal` and `add-factory-dashboard` |
| A form for intents | `add-web-portal` |
| Signing in, and what a user without rights sees | `add-web-portal`: a login screen, which takes a user name and a password since `sign-in-with-password`. An identity provider has no change yet |
| The overview pages behind Projects, Workflows, Iterations, Work items and Agent runs: the menu leads to single examples | Work items: `add-web-portal`. The others belong to the change of their screen, and have no requirement yet |
| Steps 1 and 3 to 5 of the project setup | `set-up-projects`, without a mockup; the step about iterations from `plan-iterations` |
| Review and closing of an iteration: only the finished report is shown | `plan-iterations`, without a design |
| The change itself: approvers see figures and a pull request number | `add-web-portal` shows the difference |
| Managing incidents, policies and the audit trail | Not planned as screens. Campaigns have screens without a mockup, from `run-maintenance-campaigns` |

Two details have no requirement on purpose. "Agent response" in the run trace would need someone to interpret the following steps, which are visible anyway. "Run eval replay" is the check before publishing, not a feature of its own.

## Order

1. `authenticate-services`, `add-risk-gates` (after `configure-workflows`) and `meter-model-usage`, all in phase 1
2. `add-web-portal`: from here on, people can work without the API
3. `trace-agent-runs`, then `set-up-projects`
4. `plan-iterations`, `edit-workflow-definitions` and `add-agent-console`, in any order
5. `add-factory-dashboard` and `sign-off-releases`
