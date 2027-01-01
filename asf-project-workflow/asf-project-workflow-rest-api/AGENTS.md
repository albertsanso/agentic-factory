# asf-project-workflow-rest-api

HTTP side of projects: reading them, setting them up and changing them, and comparing the workflow versions that they can follow.

## Contents

- `ProjectController`: `GET /projects`, `GET /projects/{key}`, `POST /projects`, `PUT /projects/{key}`, `POST /project-checks`, `GET /people`
- `ProjectDraftController`: `GET`, `PUT` and `DELETE /project-drafts/{key}`
- `WorkflowTemplateController`: `GET /workflow-templates`, with `class` also what a project of that class cannot choose
- `WorkflowDraftController`: `/workflow-drafts` and their `check`; `WorkflowVersionController`: `POST /workflow-drafts/{name}/publish`, `GET /workflow-versions`, one version and `retire`. Requesters read none of these
- `RefusalAdvice`: puts the reason of a refusal into its answer, for these controllers only

## Rules

- Reaches the domain only by pushing commands and queries.
- In a request `automaticMerge` may be left out, which keeps the setting; `{"enabled": false}` removes it. A response has it with `enabled` true, or null.
- Who may call what is up to `SecurityConfiguration` of the control plane. The domain decides who sees which project and which change needs the approver role `security`; the caller is the authenticated one.
- A project that the caller has no access to is answered like one that does not exist. `SeparationTest` names each operation that a requester may call.
- `ProjectRefusal.Reason` decides the status: 400 with `problems`, 403, 404, 409 or 503. Each problem names the `step` of the setup.
- A changed answer needs its example in `portal/src/api/examples` changed too (`PortalExamplesTest`).

## Dependencies

- Uses: `asf-project-workflow-core`, `asf-governance-api` (the risk classes in the answers), `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `ProjectsIT` (`asf-e2e-tests`).
