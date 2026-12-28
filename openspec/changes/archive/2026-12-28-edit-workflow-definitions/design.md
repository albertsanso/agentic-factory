# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- `WorkflowCatalogue` is built from the files at startup and holds two things: the rules that need the agents (`AgentRoles`), and which version new work of each kind gets. `TemplateReader`, `ProjectChecks` and `ProjectReader` ask it what a project may choose. Published versions are in `workflow_definition`, only ever added, and everything that runs work reads them there by name and version.
- `WorkflowDefinition` refuses what is wrong in its constructor, one problem at a time, with the stage in the text.
- A project is pinned to one version. `ChangeProjectCommandHandler` refuses another one while an iteration is active or in review.
- The policy adds its roles after the last stage whatever a definition says. A risk class can demand a gate for the specification and checks: `ProjectFloor.lacking` looks whether *some* stage has each check, and not whether an agent can still change the code after it.
- `WorkflowInterpreter` is a pure function from a trigger to the next action, in `asf-orchestrator-core`. A `core` may use other contexts only through their `api`, and the orchestrator has none.
- Agent versions are published in the portal already (`add-agent-console`), with numbers from 1000 on in the last part.

## Goals / Non-Goals

**Goals:**

- One set of rules for files and drafts, and the interpreter that runs work also judges a draft.
- An upgrade that ships new workflow versions always starts, and going back to the previous release stays possible.
- No estimate that looks like a measurement.

**Non-Goals:**

- Saying whether a process is better. The checks say what it does.
- Writing portal versions to `config/workflows` or Git. The text can be copied into a file.
- Editing the text itself. The form is the only way in, so there is one parser of files and none for people's input.
- Changing `DeliveryWorkflow` or `dbos.application.version`.

## Decisions

### 1. A draft is one row per workflow name, shared by the operators

`WorkflowDraft` (aggregate): name of the workflow, the version it is based on, title and use, content, projects to move, revision, who changed it and when. The content has the fields of a definition file, may be incomplete, and is stored as JSON of at most 64 KiB. The name is that of the base for a new version of it, or a new one for a workflow of one's own; it cannot be that of another workflow that exists.

One draft per name, as with `project_draft`: two operators who change the same process see each other's work, and the revision refuses the second of two saves. `result` comes from the base and cannot change. Only a published version that results in a change can be a base, also one from a file that is gone or that was retired.

A draft has at most 20 stages, and a stage at most 10 rework rounds, so that decision 4 stays small. These limits do not apply to files.

### 2. A portal version is an ordinary row, with what belongs to it beside it

Publishing adds the definition to `workflow_definition` and its stages, as a file does. A new table, `workflow_publication`, holds what only portal versions have: the base, person, time, reason, title and use, the difference to the base, and who retired it, when and why. So definitions stay equal by content, the insert-only rule of the old tables stays, and an older release ignores the new one.

Numbers: based on `2.0.0`, a version of the same workflow becomes `2.0.1000`, the next `2.0.1001`; a new workflow starts with `1.0.1000`. The system picks the number, and the primary key refuses the second of two at once, which tries again. A new file whose last part is 1000 or more stops the start; one that was published before keeps working. The reason is the same as for agents: without a range of its own, an operator's `simple@2.1.0` would keep a later release that ships `simple@2.1.0` from starting. A release that ships a workflow with the name of one from the portal is no problem either, as the numbers differ.

A draft that equals a published version of its workflow in content is refused and names it, unless that one was retired. This also makes a request that was sent twice harmless.

*Alternative:* let people choose the number, as the mockup shows (3.3.0). Nicer to read, and it brings the collision back.

### 3. Rules in one place, and what can be chosen in another

- `WorkflowDefinitionCheck` takes over from `WorkflowCatalogue` the rules that need the agents. Both the catalogue and drafts use it. A problem carries the stage, if it concerns one. Like the start, it reports the first problem; the form offers only roles, checks, tiers and earlier stages that exist, so few are left.
- `ChoosableVersions` answers what projects may follow: the versions of the files, and portal versions that were not retired and that `WorkflowDefinitionCheck` still accepts. `TemplateReader`, `ProjectChecks` and `ProjectReader` ask it in place of the catalogue. A project keeps a version that can no longer be chosen, with a warning, as today when a file is gone; the warning gives the reason.
- `WorkflowCatalogue` keeps deciding what new work of the default project, reviews and tests get, from files alone. `workflows.current` does not change.

A portal version whose agent role disappeared from `config/agents` does not stop the start, unlike a file: nobody could repair it. It cannot be chosen, and the log names each project that follows it.

### 4. The walk: every way through a draft

`WorkflowWalk` (pure, in `asf-orchestrator-core`, behind `WalkWorkflowQuery`) drives the real `WorkflowInterpreter` with every trigger that is possible in a state, for each tier: success, defects, failure, criteria met, unmet or broken, a gate approved or returned, and each kind of feedback from the pull request. A state is the stage, what is being waited for, the rounds used, and which checks and approvals the present change has. A stage whose agent keeps its changes clears those, as does a return to an earlier stage.

It takes the definition, the roles that keep changes, and what is demanded: approver roles by tier, checks, whether a specification must be approved. It returns:

| Found | Meaning |
| --- | --- |
| Violation | a way on which a change is delivered without a check or approval that is demanded, or after an agent changed it again; or a state from which nothing leads to a delivery. With the stages of the shortest such way |
| Who is asked | at each tier, after which stage, by the definition and by the policy |
| Most runs | how many runs a work item can have at most without a decision of a person |

This finds what `ProjectFloor.lacking` cannot: a `coder` stage added after the stage with the checks. `lacking` stays as it is for files and projects; making it stricter could turn projects that exist today into invalid ones.

`asf-project-workflow-core` reaches it through a port, `WorkflowWalks`, which the control plane implements by pushing the query. That keeps the interpreter where it is, and no context depends on the orchestrator.

*Alternative:* a second, simplified simulation in project workflow. It would drift from what really runs, which is the one thing the check is for.

### 5. The comparison with recent work

The sample is the latest 100 work items that ended in the last 90 days and followed any version of the workflow of the base. For each, base and draft are compared on what was recorded:

| Shown | From |
| --- | --- |
| Who is asked, and where nobody is any more | the tier and the policy roles of its latest assessment, as recorded, walked through both definitions |
| Checks that would run or no longer run | the definitions |
| Would have been blocked | its rework rounds against the rounds of the draft |
| Estimated cost per work item | average cost of a stage with the same agent role in the sample, added up over the stages of base and draft |

A role that did no work in the sample makes the estimate a lower bound that names the role, and so does a call without a price. The sample says how large it is; with none, only the walk is shown, which is the answer for a new project. Nothing here keeps a draft from being published: a past work item that the draft would have blocked is a fact to weigh, not an error.

It needs three lookups, each one query, in the `api` of the contexts that own the data: recent work items by workflow (work management), latest assessments of given work items (governance), and cost by work item and agent role (agent execution). Rework rounds exist in `WorkHistory`.

*Not chosen:* real runs of sample work, by decision of the owner. The spec says "computed" wherever a result could be taken for an experience.

### 6. What counts as less control

`ControlDifference` (pure) compares a draft with its base. The draft has *less control* if one of these holds, and each is listed in words:

- the gate for the specification is gone
- an approver role is gone, or its lowest tier is higher than before
- a check is gone, `fail-on` is higher, or `min-coverage` is lower or gone
- a stage whose agent only judges (its changes are discarded) is gone or stands in front of one that changes code where it did not before; the same for a check or a gate
- iterations are no longer required, or a role that approves scopes or their changes is gone

Rework rounds, parallel tasks and names are not control. Publishing such a draft needs an operator with the approver role `security` by the user configuration, as `ChangeProjectCommandHandler` asks it for a lower risk class. The role is fixed there.

The comparison is with the base alone. An operator who bases a workflow on a weak template publishes without `security`, and could have moved a project to that template before; the risk class sets the floor for both.

### 7. Publishing checks everything again, and stores it together

`PublishWorkflowDraftCommand` (name, revision, reason, actor):

1. Refuse another revision than the one that the person looked at.
2. Run the checks of decisions 3, 4 and 6 again. No result of an earlier check is kept or trusted: they take a moment, and a policy can have been activated in between.
3. For each project to move, ask `ProjectChecks` whether it could follow this definition: class, coverage, end-to-end tests, approvers, iterations. One problem refuses the publication and names the project.
4. In one transaction (`WorkflowPublications`): add the version and its publication, move the projects, append the events, delete the draft. A project that changed meanwhile rolls everything back.

The walk is asked once for the demands of the policy alone, and once for the class of each project to move. Without projects a draft can lack what some classes demand; the portal then says which classes cannot choose it, as for templates today.

### 8. A version can wait for the end of an iteration

A project whose iteration is active or in review gets the version as its *next* one: `next_workflow_name`, `next_workflow_version` and `next_workflow_by` in `project`. `Projects.settleWorkflow(project)` applies it once no iteration holds it. It is called after `IterationClosed`, and by `StartIterationCommandHandler` before it reads the version, so that an iteration that starts right after the last one was closed cannot slip through with the old version. Repeating it changes nothing.

When it applies, `ProjectChecks` decides again. If the project does not fit any more, it keeps its version, and shows the waiting one with the reason. A change of its workflow by an operator, another publication or retiring the version replaces or drops it. The event is `ProjectChanged`, with the name of the person who published.

Moving a project invalidates the approval of a scope that was submitted for its next iteration, as the digest names the version. This is so today, and the dialog says it.

*Alternative:* refuse to publish for such a project, as its settings do. With iterations of two weeks, people would have to come back on the right day.

### 9. The API

| Request | Who | Answer |
| --- | --- | --- |
| `GET /workflow-drafts` | operator, auditor | drafts with base, person and time |
| `GET /workflow-drafts/{name}` | operator, auditor | the draft, its text, and what the form can choose from; 404 |
| `PUT /workflow-drafts/{name}` | operator | 200 with the new revision; 400 for a form that cannot be read or is too large, 409 for another revision |
| `DELETE /workflow-drafts/{name}` | operator | 204 |
| `GET /workflow-drafts/{name}/check` | operator, auditor | the number it would get, problem, demands, violations, difference and less control, projects, recent work; stores nothing |
| `POST /workflow-drafts/{name}/publish` | operator | 201 with the version and each project moved or waiting; 400 with the problem, 403 if `security` is needed, 409 for another revision |
| `GET /workflow-versions/{name}/{version}` | operator, auditor | definition as text, where it came from, who published it and why, the difference, which projects follow it |
| `POST /workflow-versions/{name}/{version}/retire` | operator | 200; 409 for a version from a file |

`GET /workflow-templates` says of each version whether it came from a file or from the portal; the person and the reason are only in the request above, as requesters read the templates. Agents and services have no rule for any of these, so they get 403.

The text of a definition is written by `WorkflowFiles`, next to the reader, behind a port. A test reads what it writes and compares.

### 10. The portal

*Workflows* in the navigation, for operators and auditors.

- `/workflows`: versions by workflow with origin and the projects that follow them, and the drafts.
- `/workflows/:name/draft`: the stages in order as cards (number, agent, checks, gate), to add, move and remove; the settings of the selected stage; the text; projects to move; and the checks, computed after each save. What policy or class demand is marked with a lock and its source, and cannot be taken out while a chosen project needs it.
- `/workflows/:name/:version`: one version, with *New version from this*, *New workflow from this* and, for portal versions, *Retire*.

Before publishing, a dialog names the difference, each project with when it moves, that running work keeps its version, and whether `security` is needed. As everywhere, the server decides and the portal repeats no rule.

### 11. The journal

`WorkflowVersionPublished` has the version, its base, each changed setting with the old and the new value, whether it has less control, the projects, and the actor. `WorkflowVersionRetired` has the version and the actor. Settings hold names, tiers and numbers only; title, use and reasons stay out of the journal and are shown with the version.

## Risks / Trade-offs

- [People take the comparison for a test of the process] → It is called *Recent work, computed*, names what it cannot show, and gives costs as an estimate. The advice in the README is to move one project first.
- [The walk grows too large] → At most 20 stages and 10 rounds, visited states are kept, and a test holds the largest draft to one second.
- [An operator moves many projects to a poor version] → Work that has started keeps its version, moving back is a change of the project, and a retired version cannot be chosen again.
- [Portal versions are only in the database] → Backups cover them, and the text can be kept as a file under a number below 1000.
- [Weakening by choosing a weak base] → See decision 6; policy and risk class hold in any case.
- [The shipped template moves on, and a copy does not] → A project on `simple@2.0.1000` sees `simple@2.1.0` as newer once it ships. A workflow with a name of its own gets no such hint; its page names the base.

## Migration Plan

`V9__workflow_drafts.sql` adds `workflow_draft`, `workflow_publication` and three columns to `project`. `dbos.application.version` stays, as no workflow step changes. Only the control plane is replaced. Before the upgrade, a file whose last number is 1000 or more must have been published or be renumbered.

Going back: the old release ignores the new tables and columns. Projects on a portal version keep it, as with a file that is gone, and running work finishes. A version that waits for the end of an iteration is not applied until the next upgrade.
