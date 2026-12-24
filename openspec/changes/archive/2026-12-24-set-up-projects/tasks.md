# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. Each group leaves `scripts/verify.sh all` green and can be merged alone: until group 4 nobody can set up a project, so everything is in the default project.

## 1. Projects and their separation

- [x] 1.1 Add the aggregate `Project`, `ProjectRepository`, the port `People`, `V6__project.sql` and `persistence.project`, with one project at most per repository and a revision. Verify in unit tests that a malformed key and the key `default` are refused, and on PostgreSQL that a repository in two projects and an outdated revision are refused, also for two writers at once.
- [x] 1.2 Add `Projects` to `asf-project-workflow-api` with its queries and adapter, and let `ApiUsers` implement `People`. Verify in handler tests a repository with and without a project, access of a member, an outsider, an operator and an auditor, and that a removed user has none.
- [x] 1.3 Store the project with each work item (`V13__project.sql`), and let intents, reviews and requests for tests take project and workflow version from `Projects`. Verify in handler tests that a repository of another project is answered like an unknown one, that work keeps its project when the repository moves, and on PostgreSQL that existing rows and inserts without the column are in `default`.
- [x] 1.4 Add the interceptor for `/work-items/{id}` and `/gates/{id}`, and filter work items, decidable gates and repositories by access. Verify in `FirstSliceTest` that an outsider gets the same status and body as for an unknown ID on every path and method, that nothing changes, and that pages of the list stay full.
- [x] 1.5 Add `SeparationTest` over all mappings that a requester may call. Verify that it fails for a new mapping that is neither below the two paths nor listed with a reason.
- [x] 1.6 Show the project with a work item, in lists, with a gate and in the provenance, filter the list by it, and show it in the portal. Verify in `FirstSliceTest`, `PortalExamplesTest` and the tests of the pages.

## 2. Risk classes in the policy

- [x] 2.1 Let `Policy` have risk classes and its examples a class, store them in a column of their own (`V7__risk_class.sql`), and read them in `PolicyFiles`. Verify that:
  - a class that weakens an approval, an unknown check and an example with an unknown class are refused by name;
  - `1.0.0` as published before stays equal to its file.
- [x] 2.2 Compute the required roles from policy, class and project, and store the class with the assessment. Verify in `RiskAssessorTest` each source alone and together, a tier raised by an agent and an unreadable change; and in the test of the mapper that a row without a class is read.
- [x] 2.3 Judge each work item by its class in the comparison, and give requesters without `security` only the number of work items. Verify in `FindPolicyComparisonQueryHandlerTest` and `FirstSliceTest`.
- [x] 2.4 Refuse to activate a version that lacks a class in use. Verify in `ActivatePolicyCommandHandlerTest`.
- [x] 2.5 Ship `config/policies/1.1.0` with the classes of the design and examples for each. Verify in `PolicyFilesTest` that it is valid and gives the results of `1.0.0` for every example without a class, and in `PolicyPublicationTest` that an installation with `1.0.0` keeps it active and a new one starts with `1.1.0`.

## 3. Workflow, approvers and budgets of a project

- [x] 3.1 Read `description` in `WorkflowFiles`, outside of the published content, and add `config/workflows/standard-1.0.0.yaml` and descriptions to the shipped versions of `simple`. Verify in `WorkflowPublicationTest` that published versions accept a new description, and in `WorkflowInterpreterTest` that `standard` asks at tier 1 and 2.
- [x] 3.2 Let the startup checks and `TrialStages` cover the versions that projects use besides the current ones. Check each version against the repositories that use it. Verify in tests that a coverage that cannot be measured for a repository of the project stops the start, that one of another project does not, and that a missing approver is logged with the project.
- [x] 3.3 Decide gates and accepted findings by the approver roles in the project of the work item. Verify in `GateTest`, the handler tests and `AcceptFindingCommandHandlerTest`:
  - a role without an assignment, an assignment without the role, and an operator who is no member;
  - a replaced approver at an open gate;
  - the default project, which stays as it is.
- [x] 3.4 Take the budgets of new work from its project. Verify in `CheckBudgetCommandHandlerTest` and `FindBudgetQueryHandlerTest` a project with both, one and no budget, and a change before and after the first model call.

## 4. Setting up projects through the API

- [x] 4.1 Add `ProjectChecks` with every rule of the spec, each problem with its step. Verify each scenario of `project-setup` about templates, floor and approvers in unit tests, including the warning about too few different people and a coverage that cannot be measured.
- [x] 4.2 Add the commands to set up and change a project, with the approver role `security` where the design asks for it, and the events `ProjectSetUp` and `ProjectChanged`. Verify in handler tests each refusal, and in `AuditJournalTest` the entries with old and new values.
- [x] 4.3 Add `asf-project-workflow-rest-api` with the calls of the design except drafts, and their access rules. Verify in `FirstSliceTest` each status code and role, that an outsider cannot tell a project from an unknown one, and that the rules of `asf-architecture-tests` cover the module.
- [x] 4.4 Add the drafts. Verify that they survive a restart, that a requester gets none, that more than 64 KB are refused, and that creating the project removes its draft.
- [x] 4.5 Add `ProjectsIT` to the end-to-end tests: two projects with other classes, members and budgets. Verify that:
  - an intent runs with the workflow and budget of its project, and its change waits for the approvers of that project;
  - a member of one project sees nothing of the other.
- [x] 4.6 Describe projects in the README: how to set one up with `curl`, what the default project is, who sees what, the classes, and the notes on upgrading and going back. Verify with `ReadmeChecksTest`, and run the commands as written.

## 5. The portal

- [x] 5.1 Add the pages of projects: the list, with the repositories that have no project for operators, and one project with what it lacks. Verify in the tests of the pages for a member, an operator and an auditor, with axe.
- [x] 5.2 Add the setup in four steps, with drafts, the comparison of templates and problems at their step. Verify an interrupted setup, a double click on the confirmation, a repository taken meanwhile, no active classes, and a requester who opens the address; with the keyboard and at 360 pixels.
- [x] 5.3 Add changing a project, with the difference shown before it is saved. Verify an outdated revision, and a change that needs `security` for an operator without it.
- [x] 5.4 Extend `PortalIT`: an operator sets up a project after an interruption, and a member submits an intent to it. Verify with `scripts/verify.sh portal`.

## 6. Final check

- [x] 6.1 Extend `UpgradeIT`: work in flight during the upgrade finishes in the default project, everybody sees it, and a project can be set up afterwards. Verify that the previous release still accepts intents on the migrated database.
- [x] 6.2 Update the root `AGENTS.md` and `docs/requirements/project-structure-and-modules.md` ("First slice"). Verify that every new module is in its parent's table.
- [x] 6.3 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [ ] 6.4 **(owner)** Activate policy `1.1.0` in the real installation and set up one project with a colleague as a member. Verify that somebody outside it does not see its work.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
