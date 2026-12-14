# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes.

## 1. Project workflow owns the definitions

- [x] 1.1 Add `WorkflowRef` to `asf-platform-kernel`, and let `CompiledWorkflow` refuse repeated stage IDs; and verify in `CompiledWorkflowTest` that a repeated stage is refused with its ID, and in a new `WorkflowRefTest` that a reference reads `simple@1.0.0` and that an empty name or version is refused
- [x] 1.2 Create `asf-project-workflow-core` with the definition and its stages, `WorkflowCatalogue` and the outbound port; add it to the POMs and write its `AGENTS.md`; and verify with a new `WorkflowCatalogueTest`: each invalid case of the spec is refused with file and stage, two files with the same version are refused with both names, 1.10.0 is higher than 1.9.0, only the configured workflow counts, and a missing one is reported
- [x] 1.3 Add `PublishWorkflowsCommand`, `FindCurrentWorkflowQuery` and `FindWorkflowQuery` with their handlers, and verify with unit tests: a new version is stored, the same content again changes nothing, different content is refused and then nothing of the same start is stored, and a version without a file is still found
- [x] 1.4 Add `asf-project-workflow-persistence` with the schema `project_workflow`, whose `V1` also inserts `simple@1.0.0`, and register the schema in `PlatformConfiguration`; add the interface `Workflows` to the api and `asf-project-workflow-adapter-api` with `WorkflowsAdapter`; and verify in `FirstSliceTest` that `Workflows.find` returns the built-in version with its stages in order and its rework limit

## 2. The control plane reads the files

- [x] 2.1 Add `config/workflows/simple-1.0.0.yaml` and `WorkflowFiles` in `asf-control-plane-runtime`, and verify with a new `WorkflowFilesTest`: the shipped file equals the definition that `V1` inserts, and an unknown key, a `gate`, a missing key, a wrong type and an empty file are refused with the file, and with the stage where there is one
- [x] 2.2 Wire the catalogue with `ASF_WORKFLOWS_DIR`, `ASF_WORKFLOW` and `ASF_AGENTS_DIR`, register the handlers, and publish before the web server, the outbox relay and DBOS start; let `Factory` set the two directories; and verify with a new test that starts the application on one database several times: it does not start with an unknown role or with changed content of a published version, no port was opened and nothing was stored then, and it starts after the correction

## 3. Work items keep their version

- [x] 3.1 Give `WorkItem` its `WorkflowRef`, set by `SubmitIntentCommandHandler` from `Workflows.current()`, with `V7` of `work_management`, the mappers and `WorkItemView`; return it as `workflow` from `GET /work-items/{id}` and `POST /intents`; and verify in `SubmitIntentCommandHandlerTest` that a new work item gets the current version, in `WorkItemTest` that retry, answer and resume keep it, and in `FirstSliceTest` that the answer contains `simple@1.0.0`, also for a row inserted without the new columns
- [x] 3.2 Pass the workflow in `ChooseActionQuery`, add the step `findWorkflow` to every transition of `DeliveryWorkflow` except `cancelled`, remove the hard-coded workflow from `OrchestratorConfiguration`, and set `dbos.application.version` to `"3"`; and verify in `DeliveryWorkflowTest` that the workflow of the work item decides, not the current one, and that the definition is read in a step before the decision, and with a new test that `CompiledWorkflow`, with and without `rework`, survives `DBOSJavaSerializer`
- [x] 3.3 Add `WorkflowVersionsIT` to `asf-e2e-tests`, with its own `Factory` and workflow directory, and verify: while a work item runs on 1.0.0, a version 1.1.0 with a third stage and another rework limit is added, the file of 1.0.0 is removed and the control plane is restarted; the running work item is blocked, retried and done without the third stage; a new one runs the third stage; and after the file of 1.1.0 is replaced by that of 1.0.0, the next one starts with 1.0.0

## 4. Documentation

- [x] 4.1 Describe in the README how to change the workflow: the file format, that a change needs a new version, which version new work gets, how to go back, that a new role needs a restart of worker and tool gateway first, and what happens to running work; add the new variables and the control plane to `ASF_AGENTS_DIR` in the configuration table, the upgrade and going back to "Upgrade", and correct the sentence on the 3 rework rounds; and verify that the example in the README is the shipped file
- [x] 4.2 Correct the root `AGENTS.md` (workflow definition, `config/workflows`, module table) and `docs/requirements/project-structure-and-modules.md` (module lists and counts, dependency of work management on project workflow, "First slice"); and verify with `grep -rn -i "hard-coded"` that no document still calls the workflow hard-coded, apart from archived changes

## 5. Final check

- [x] 5.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass
- [x] 5.2 Start the previous release, leave one work item blocked, upgrade as the README describes and retry it, and verify that it finishes with `simple@1.0.0`; then go back as described and verify that a new intent is accepted
