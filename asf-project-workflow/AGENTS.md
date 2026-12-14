# asf-project-workflow

Bounded context for projects and workflow definitions. So far only definitions exist: the control plane reads them from `config/workflows`, stores each version once and gives work items the one they follow. Runs inside the control plane.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-project-workflow-api](asf-project-workflow-api/AGENTS.md) | Contract of the workflow definitions. |
| [asf-project-workflow-core](asf-project-workflow-core/AGENTS.md) | Definitions, their validation and publication. |
| [asf-project-workflow-adapter-api](asf-project-workflow-adapter-api/AGENTS.md) | Serves `Workflows` in process, through the buses. |
| [asf-project-workflow-persistence](asf-project-workflow-persistence/AGENTS.md) | JPA implementation of `WorkflowDefinitionRepository`. |

Planned but not present yet: projects, templates and `-rest-api`.
