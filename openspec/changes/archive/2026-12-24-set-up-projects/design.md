# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- `config/repositories.yaml` is read by the execution process, which clones, and by the control plane for `github` and `base`. `SubmitIntentCommandHandler` asks `SandboxApi.repositories()` for the names.
- New work gets `Workflows.current(kind)`: the highest version, among the files, of the workflow that a setting names. Startup checks look only at these current versions (`requireMeasurableCoverage`, `warnAboutRolesNobodyHas`, `TrialStages`).
- Users, their role and their approver roles come from the users file (`ApiUsers`), which implements `Approvers` of governance and `SecurityApprovers` of quality. Both ask by user alone.
- `AccessRules` decide by path and role. Every requester reads all work, through 20 calls below `/work-items/{id}` and `/gates/{id}` in five contexts.
- `RiskAssessor` gets tier and roles from the active policy, and the assessment stores both. `WorkflowInterpreter` already opens a gate after the last stage for these roles, whatever the definition says.
- Budgets are stored for a work item at its first model call, from one `BudgetAmounts` bean.
- A policy comparison names work items and is open to every user.

## Goals / Non-Goals

**Goals:**

- One place decides which project a repository belongs to, and one decides who may see a project.
- A new endpoint about a work item is separated by default, or a test fails.
- Without a project, the factory behaves as it does today.

**Non-Goals:**

- Groups of people, or an identity provider. A project names users of the users file.
- A workflow per project for reviews and for requests for tests. They keep the global ones; approvals, members and budgets of the project apply to them, and what a class demands of a workflow does not.
- Moving work between projects, and deleting projects. A project without repositories gets no new work.
- Hiding repositories on GitHub or the logs of the processes: whoever reads those sees all projects.
- A different set of agent versions per project.

## Decisions

### Projects are data, set up through the API

`Project` is an aggregate in `asf-project-workflow-core`, stored in the schema `project_workflow`, with a revision that a change must name. The setup in the portal and the draft that survives an interruption need a store that people write to.

What can weaken control stays in files that are reviewed: the policy with its classes, the workflows, which repositories exist, and who *can* approve. A project only chooses among them.

Alternative: **a file per project.** It fits the rest of the configuration, but a new project would need a restart, which UC-13 is about avoiding, and the guided setup would have nothing to write to.

### The default project is a rule, not a row

A repository that no project names belongs to `default`. Its workflow is `Workflows.current(INTENT)`, its budgets are the settings, everybody has access, and every approver role counts for whoever has it. It has no class.

So an upgrade needs no data, a repository that is added to the file works as before, and there is no special project that somebody could edit. The key `default` is reserved.

Alternative: **a stored default project.** It would have to follow the settings and the users file, or drift from them.

### Projects are asked through one interface

`Projects` in `asf-project-workflow-api`, implemented by `-adapter-api`:

- `ofRepository(repository)` and `find(key)` answer with a `ProjectView`: key, name, workflow version, class, budgets, additional approvals.
- `accessOf(user)` answers *all* or a set of keys.
- `approverRolesOf(user, key)` answers the roles that count there.
- `classesInUse()`.

Core asks a port `People` (names, roles, approver roles), which `ApiUsers` implements. `Approvers.rolesOf(user)` becomes `rolesOf(user, workItemId)` for gates and accepted findings. For activating a policy, which concerns every project, it stays by user alone.

An approver role counts in a project if the users file gives it **and** the project assigns it. So an operator cannot make somebody an approver whom the users file does not name, and that file stays the one to audit.

### The work item holds its project

`work_management.work_item` gets the column `project`, not null with the default `'default'`, which stays so that the previous release can still insert. `WorkItemView` carries it. The handlers of intents, reviews and requests for tests get it from `ofRepository`, together with the workflow version, in one answer.

Other contexts look it up through `WorkItemApi` and store no copy, except the assessment, which keeps the class that it followed.

### Separation is enforced in one place, by path

A `HandlerInterceptor` of the control plane handles every path below `/work-items/{id}` and `/gates/{id}`: it looks up the project of the work item and answers 404, with the body of an unknown one, if the caller has no access. It covers all methods.

Lists cannot be handled by path. `FindWorkItemsQuery`, `FindDecidableGatesQuery` and `FindRepositoriesQuery` get the access of the caller and filter in the database or before counting, so pages stay full.

`SeparationTest` walks through all mappings of the process that a requester may call. Each must be below one of the two paths, or be named in a list in the test with the reason why it needs no check or does its own. A new endpoint fails the test until somebody has thought about it.

A submission to a repository of somebody else's project gets the answer for an unknown repository.

Alternatives:

- **A check in each controller or handler.** 20 places today, and the next one is forgotten silently.
- **Row-level security in PostgreSQL.** Strong, but the sweeps, the outbox and the workflows act for nobody, and the tables of five schemas have no project.

### Operators and auditors see every project

Operators unblock work, replay events and set budgets for the whole factory, and an auditor who sees only some work cannot vouch for the rest. They get no right to approve from it: that needs membership and an assignment.

Alternative: **operators per project.** It needs a second role besides, for the factory itself. It can come later without changing what is stored.

### Risk classes are part of a policy version

```yaml
# policy.yaml, from version 1.1.0 on
risk-classes:
  low: {}
  medium:
    checks: [secrets, code, dependencies, tests]
  high:
    approvals: { code-owner: 1, security: 2 }   # besides the approvals above, which always apply
    specification: true                         # a gate of the requester about the specification
    checks: [secrets, code, dependencies, tests]
```

- The roles of a change are those of the policy, of the class and of the project at the final tier. `RiskAssessor` computes them, so the assessment, the gate and `WorkflowInterpreter` need no new step, and `dbos.application.version` stays.
- A class or project that names a role from a higher tier on than the level below it is refused. It would have no effect and look as if it had.
- `specification` and `checks` are demands on the workflow version. They are checked when a project is set up or changed. The approvals need no such check: they apply whatever the workflow says.
- Examples in `tests.yaml` can name a `class`.
- Classes are stored in a column of their own, null for versions without them. So `1.0.0` stays equal to its file, and the previous release can still read an active version.
- `ActivatePolicyCommand` asks `classesInUse()` and refuses a version that lacks one. If an activation and a setup happen at the same moment and a class is missing afterwards, the assessment finds no decision and blocks the work, as `policy-management` demands.

The shipped `1.1.0` is `1.0.0` with these classes. An installation that exists activates it when it wants projects; a new one starts with it.

Alternative: **a file of its own for classes.** It would need versions, activation, examples and a comparison again.

### Two templates, described outside of what is published

A definition file can have a `description` with `title` and `use`. It is read from the file and not stored, so it can be corrected, and files that are published stay valid. Stages, gates and checks shown for a template are computed from the definition, so they cannot contradict it. The mockup's *agent autonomy* is shown as what it means: the lowest tier from which people approve.

Only versions with a file can be chosen, as for new work today.

`standard@1.0.0` has the stages of `simple@2.0.0`, and its last gate asks a code owner from tier 1 on and security from tier 2 on. Design, plan and release, which the overview names for Standard, come as later versions with the changes that build them.

Alternative: **wait with Standard until all its stages exist.** Then there would be one template and nothing to choose.

### Setup is checked by the same code that saves

`ProjectChecks` in core answers a list of problems, each with the step that it belongs to. `POST /project-checks` runs it without saving; `POST /projects` and `PUT /projects/{key}` run it again. The database has the last word on a repository in two projects (a unique key).

A version that needs a coverage is refused for a repository without coverage settings. Today that stops the start (`CoverageSettings.requireMeasurable`, for every repository). Without the check, a project that was accepted would keep the control plane from starting again. The startup check then looks at each version with the repositories that use it.

| Call | Who | Answer |
| --- | --- | --- |
| `GET /projects`, `GET /projects/{key}` | everybody, for the projects that they have access to | settings, members, approvers, what is missing, newer version |
| `POST /projects`, `PUT /projects/{key}` | operators | 201 or 200; 400 with the problems; 409 for an outdated revision or a taken repository; 403 without `security` where it is needed |
| `POST /project-checks` | operators | the problems, also none |
| `GET /workflow-templates?class=` | everybody | versions, whether they can be chosen and why not, classes |
| `GET /people` | operators | names and approver roles, for the forms |
| `GET`, `PUT`, `DELETE /project-drafts/{key}` | operators | the entries of a setup, unchecked, at most 64 KB |

Drafts are on the server because the portal keeps nothing in the browser. All operators share them, and creating the project deletes its draft in the same transaction.

### Weakening a project needs `security`

Changing the class, or taking a repository out of a project, needs an operator who also has the approver role `security`, asked of the users file and not of the project. Otherwise an operator could lower the floor alone, which is what `manage-policies-as-code` prevents for the policy. Moving a repository is taking it out of one project and adding it to another, in two calls.

### Problems after the setup are shown, not enforced

A policy activated later, or a user removed from the file, can leave a role without anybody. `ProjectChecks` runs again when a project is read, and at startup for the log. The work waits at its gate, as it does today for a role that nobody has. Refusing the activation instead would let one project hold up a stricter policy for all.

### Every change is an event

`ProjectSetUp` and `ProjectChanged` carry the settings that changed, with old and new values. `AuditEvents` maps them to entries without a work item, as for policies.

## Risks / Trade-offs

- [A path or list forgets the separation, and work leaks] → One interceptor, and `SeparationTest` over all mappings.
- [A repository that is added to the file is open to everybody until a project takes it] → It is so today. The README says to add the repository to a project before the first intent, and the portal shows operators which repositories have none.
- [Past work of a repository stays in the default project and readable by all] → Said in the review step. Moving it would change who saw what in the journal.
- [Policy `1.1.0` must be activated before the first project] → The setup says so and names the version.
- [Small teams have no two people for tier 3] → The setup warns and does not refuse, as the tier may never occur.
- [The interceptor looks up a work item more per request] → One read by primary key; the portal polls few pages.
- [Going back to the previous release shows all work to every user, and applies no class] → Stated first in the notes on going back.

## Migration Plan

1. Deploy the control plane. The migrations add tables and columns with defaults; nothing else changes, and open workflows can go on.
2. For projects: compare and activate policy `1.1.0`, give approvers their roles in the users file, and set up the first project.

To go back: the previous release ignores projects and classes. Before that, remove users who must not see all work, and expect that work in progress is approved by whoever has the role. Tables and columns can stay; projects apply again after the next upgrade, and work that was submitted meanwhile is in the default project.
