# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes and registers new handlers in `BusConfiguration`. Each group leaves `scripts/verify.sh all` green. Pull requests: groups 1 and 2, then 3 to 5, then 6.

## 1. Deployments without a release

- [x] 1.1 Give `Deployment` a commit and make its release optional, with a migration that fills the commit of existing rows. Verify in the handler tests of deployments and a persistence test that releases behave as before and a repeated report is stored once
- [x] 1.2 Ask the platform for every repository with a production environment, and add `POST /deployments` with its rule. Verify in handler tests, `FirstSliceTest` and `SeparationTest` each role, and that an unconfigured repository is refused
- [x] 1.3 Work out the work items between two production deployments and record `ChangesDeployed`, which work management stores. Verify each scenario of the `release-management` delta, and that a deployment of a release is not counted twice

## 2. Verification of deployments

- [x] 2.1 Create `asf-operations` (`-api`, `-core`, `-persistence`, `-adapter-api`, `-rest-api`) with its schema. Verify that `./mvnw test` passes the architecture rules
- [x] 2.2 Read `telemetry` of repositories and the server settings, and write `asf-operations-adapter-prometheus`. Verify each invalid setting stops the start by name, and the client against a local HTTP stub
- [x] 2.3 Write `Comparison` and `DeploymentCheck` with `VerificationSweep`. Verify on a fixed clock each scenario of the `deployment-verification` delta
- [x] 2.4 Show checks over `GET /deployment-checks` (the portal pages come in 5.1), and tell people of a regression in Slack. Verify with `SeparationTest`, `NoticeTextTest` and an end-to-end test with a fake Prometheus
- [x] 2.5 Describe telemetry and reporting deployments in the README. Verify that `ReadmeChecksTest` passes

## 3. Incidents and their analysis

- [x] 3.1 Add the role `monitor` and `POST /alerts`. Verify each scenario of "Alerts are received" and that a monitor may call nothing else
- [x] 3.2 Add the result `incident`, `incident@1.0.0`, the artifact type `incident-report` and the agent `sre`. Verify in `WorkflowFilesTest`, `AgentFilesTest`, `ArtifactTypeFilesTest` and `WorkflowInterpreterTest`
- [x] 3.3 Write `Incident`, its work item, the preparation and the publishing of the report, also after a regression. Verify each scenario of "Alerts are analysed" in handler tests and that alert text is fenced

## 4. Runbooks and actions

- [ ] 4.1 Publish runbooks from `config/runbooks` and approve them by digest. Verify "Runbooks are approved" and each invalid file
- [ ] 4.2 Add the gate subject `ACTION` with the role `on-call`, in portal and Slack. Verify each scenario of the `human-gates` delta and of "Actions need an approved runbook"
- [ ] 4.3 Start the approved workflow with `asf-operations-adapter-github`, once, and check recovery. Verify "An action runs once" and "Recovery is checked", with a kill in `RecoveryIT`
- [ ] 4.4 Add closing and hotfixes. Verify "Hotfixes are ordinary work" and "Incidents respect project access"

## 5. Portal and documentation of incidents

- [ ] 5.1 Build the pages of incidents and show action gates in approvals. Verify with component tests, `PortalExamplesTest` and `PortalIT`
- [ ] 5.2 Add `IncidentIT`: an alert becomes a report, an approved rollback and a recovery. Verify that it passes in `other-e2e`
- [ ] 5.3 Describe alerts, runbooks and actions in the README. Verify that `ReadmeChecksTest` passes

## 6. Escaped defects

- [ ] 6.1 Add `DefectEscape` with its endpoints in work management. Verify who may name and withdraw, and the journal entries
- [ ] 6.2 Add the figure and its list to `DeliveryFigures` and the dashboard. Verify each scenario of the `factory-reporting` delta
- [ ] 6.3 Update the README, the root `AGENTS.md`, `docs/requirements/portal-screens.md` and "First slice". Verify that `openspec validate --all --strict` and `scripts/verify.sh all RecoveryIT UpgradeIT` pass

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
