# asf-project-workflow-api

Contracts of the workflow definitions and of projects.

## Contents

- `CompiledWorkflow`: name, version and ordered `Stage`s (id, agent role, optional `Rework`: the earlier stage that defects lead back to, and the most rounds; optional `Gate`: the stage that requested changes return to, and the lowest risk tier at which each approver role is required), ready to interpret
- `CompiledWorkflow.Tasks`: a stage with it runs the tasks of the plan from the stage before it, at most `maxParallel` at a time
- `Workflows`: the version that new work starts with, and any published version by its `WorkflowRef`
- `CompiledWorkflow.feedbackStage()`: where feedback of the pull request returns, the first stage if the definition names none
- `Projects`: the project of a repository, a project by its key (`ProjectView`, also of the default one), what a user may see (`ProjectAccess`), the approver roles that count for a user in a project, and the risk classes in use
- `ProjectSetUp`, `ProjectChanged` (with a `ProjectSettingChange` for each setting): events for the audit journal
- `CompiledWorkflow.Result`; `Workflows.current(WorkKind)`, empty if that kind of work has no workflow
- `CompiledWorkflow.iterations`: whether projects must work in iterations and who approves their scope, null for versions without it; `specifies()`: whether the first stage writes a specification
- `CompiledWorkflow.release`: who signs off releases, whether they sign, and whether an audit pack is made; null for versions whose projects have no releases
- `ProjectView.iterations`: the length and capacity of iterations, null for continuous flow; `Projects.maySubmit`: whether a user may submit intents to a project
- `ProjectView.automaticMerge`: up to which tier changes merge without a person and the share that people review, null where people merge everything; `Workflows.automaticMerge(ref, tier)`: what a version lacks for that, empty if it fits

## Rules

- A stage with `Exit` criteria (checks, `fail-on`, minimum coverage) needs `Rework`.
- A workflow needs at least one stage, each with its own ID; the stage list is immutable.
- `Rework` must name an earlier stage and allow at least one round.
- `signature` of a `Gate` or of `Iterations` is never null and is a `Boolean`: DBOS cannot read a stored record whose new `boolean` is missing. Do the same for a new flag.
- `Gate` names its own stage or an earlier one and at least one approver role.

- `Projects` answers with the state of now: do not keep an answer. `ProjectView.DEFAULT` is the key of the default project, whose `riskClass` is null; a null budget is the default of the factory.
- `ProjectSetUp` and `ProjectChanged` are matched by their simple class names, so renaming one strands pending ones.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-orchestrator-core`, `asf-orchestrator-dbos`, `asf-work-management-core`, `asf-governance-core`, `asf-project-workflow-adapter-api`, `asf-project-workflow-persistence`

## Tests

`./mvnw test -pl asf-project-workflow/asf-project-workflow-api -am` (`CompiledWorkflowTest`). Also covered by `WorkflowInterpreterTest` (`asf-orchestrator-core`).
