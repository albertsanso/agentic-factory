# Proposal

## Why

The factory has no notion of a project. All repositories share the same workflow, approvers and limits, and every user sees all work, so two teams cannot share one factory unless they trust each other with everything (UC-13).

## What Changes

- Set up a project with repositories, members, approvers, a budget per work item and one version of a workflow template.
- **Hide the work of a project from requesters outside it.** Operators and auditors keep seeing all work.
- Add risk classes to the policy about changes: each class can ask for more approvals, for an approved specification and for checks. A project has one class, and only templates that fit it can be chosen.
- Describe and compare the templates, and ship a second one, Standard, which asks people earlier than Simple.
- Guide operators through the setup in the portal, as in screen 02 of the [mockups](../../../../docs/requirements/portal-screens.md).
- Keep everything that has no project in the *default project*, which works as the whole factory does today. An upgrade changes nothing until somebody sets up a project.

## Capabilities

### New Capabilities

- `project-setup`: projects, their settings, who sees them and how they are set up

### Modified Capabilities

- `intent-intake`: requesters name and list only the repositories of their projects
- `service-authentication`: the rights of requesters end at their projects, and approver roles count where a project assigns them
- `human-gates`: risk classes and projects can add approvals
- `policy-management`: risk classes are part of the policy, and its comparison does not reveal the work of other projects
- `run-budgets`: the budgets of a project replace the defaults
- `workflow-definitions`: a project keeps its version, and definitions can be described
- `change-verification`: findings are accepted by security approvers of the project
- `audit-trail`: setting up and changing projects is recorded
- `web-portal`: work is shown with its project

## Impact

- **Affected:** `asf-project-workflow` (core, api, persistence, new `-rest-api`), `asf-work-management`, `asf-governance`, `asf-quality`, `asf-control-plane-runtime`, the web portal, `config/workflows/`, `config/policies/`.
- **Roadmap phase:** 3
- **Depends on:** `configure-workflows`, `manage-policies-as-code`, `add-run-budgets`, `add-web-portal`
- **Boundary:** Editing the stages of a template belongs to `edit-workflow-definitions`. Until then a custom template is a file in `config/workflows/`, as today.
- **Boundary:** The iterations of a project, their step in the setup and the rule that a template changes only between iterations belong to `plan-iterations`.
- **Boundary:** The Regulated template belongs to `sign-off-releases`, which brings the releases and signatures that it is made of. This change ships Simple and Standard.

## Decided

- A repository belongs to one project at most, so that its work has one budget and one set of approvers. `config/repositories.yaml` still says which repositories exist.
- Risk classes are part of the versioned policy, so that they are reviewed, compared and activated like it.
- Work and repositories without a project belong to the default project.
