# asf-project-workflow

Bounded context for projects and workflow definitions. The control plane reads the definitions from `config/workflows`, stores each version once and gives work items the one they follow. People set up projects over HTTP: which repositories belong together, who sees and approves their work, and which workflow version, risk class and budgets it gets. Runs inside the control plane.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-project-workflow-api](asf-project-workflow-api/AGENTS.md) | Contracts of the workflow definitions and of projects. |
| [asf-project-workflow-core](asf-project-workflow-core/AGENTS.md) | Definitions, their validation and publication; projects, who has access to them, and the checks of their settings. |
| [asf-project-workflow-adapter-api](asf-project-workflow-adapter-api/AGENTS.md) | Serves `Workflows` and `Projects` in process, through the buses. |
| [asf-project-workflow-persistence](asf-project-workflow-persistence/AGENTS.md) | Implementation of `WorkflowDefinitionRepository`, `ProjectRepository` and `ProjectDraftRepository`. |
| [asf-project-workflow-rest-api](asf-project-workflow-rest-api/AGENTS.md) | HTTP side of projects, their setup and the templates. |

## How it fits together

A project may let the factory merge low-risk changes; `AutomaticMergeFit` says which workflow versions a change can be merged with, and other contexts ask `Workflows.automaticMerge`.

A repository that no project names belongs to the *default project*, which is a rule and never a row: it follows the settings of the factory, is open to everybody and has no risk class. Other contexts ask `Projects` and never decide by themselves which project something belongs to, who sees it or whose approver role counts. Work management stores the key of the project with each work item, for good; everything else about a project applies as it is at the moment.

Operators edit a workflow as a draft, which `DraftChecks` judges and `PublishWorkflowDraftCommand` turns into a version beside those of the files (`workflow_publication`). Projects that the draft names move to it, at once or when their iteration is closed. A portal version can be retired.

## Builds

A definition may result in a `diagnosis` (`WorkKind.DIAGNOSIS`, `ASF_DIAGNOSIS_WORKFLOW`): one stage, whose agent produces a diagnosis and keeps no changes.
