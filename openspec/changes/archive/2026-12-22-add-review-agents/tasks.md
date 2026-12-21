# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it, and update those `AGENTS.md` files in the same task. Each group leaves `./mvnw verify` green and can be merged alone: `simple@1.2.0`, which turns everything on, is only shipped in group 8.

## 1. Agents that cannot change the code

- [x] 1.1 Add `changes: collect | discard` to `agent.yaml` (`AgentCatalogue`, `AgentVersion`, a Flyway migration of `agent_execution`, content hash), `collect` when absent; and verify in `AgentCatalogue` tests and `AgentPublicationTest` that an unknown value stops the start naming the folder, and that the published versions of `coder` and `tester` are not seen as changed
- [x] 1.2 Make `FinishRunCommandHandler` store the report, drain egress and remove the sandbox, but never ask for changes when the version discards them; and verify with handler tests for success and defects that no change set is stored and that the next grant names the change that the run started from (spec: Changes of an agent can be discarded)

## 2. Findings in reports

- [x] 2.1 Ship `config/artifact-types/report/2.0.0.json` with `findings`; render the findings in `ArtifactContents.reportText` and in the text of a defects outcome; and verify with tests that a `report@1.0.0` reads as before, and that history, `StageResults` and `DefectsFound` of a `report@2.0.0` hold location, severity and consequence
- [x] 2.2 Verify in `AgentTest` that the worker sends the schema of `report@2.0.0` as the shape of the answer and asks again when a finding has an unknown severity, and in the tests of the LLM gateway that the schema uses only what the output format supports
- [x] 2.3 Write `config/agents/reviewer/1.0.0` and `config/agents/security/1.0.0` (`changes: discard`, `read_file`, `run_command`, `produces: report 2.0.0`), with prompts that treat earlier reports as claims, judge each finding of `factory-checks`, and answer `defects` only for what harms; and verify that `AgentFilesTest` publishes them

## 3. Exit criteria in the workflow

- [x] 3.1 Add `exit` (`checks`, `fail-on`, `min-coverage`) to `Stage`, `WorkflowDefinition`, `CompiledWorkflow`, `WorkflowFiles` and the persistence with its migration, with the rules of the delta spec; and verify in `WorkflowFilesTest`, `WorkflowCatalogueTest` and `WorkflowPublicationTest` that each invalid form names file and stage, and that `simple@1.0.0` and `1.1.0` are not seen as changed
- [x] 3.2 Add `Action.VerifyStage` and `Trigger.StageVerified` (passed, failed, broken) to `WorkflowInterpreter`; and verify in `WorkflowInterpreterTest` that criteria come before the gate, that a failure reworks or blocks like defects, that a broken one blocks, and that a stage without `exit` behaves as before

## 4. The quality context

- [x] 4.1 Move `PatchReader` and `ChangedFile` to `asf-platform-kernel` and let them give added and removed lines with their numbers; and verify that the tests of governance pass unchanged and new kernel tests cover line numbers over several hunks, moved files and ISO 8859-1
- [x] 4.2 Create `asf-quality` with `-api`, `-core`, `-persistence` (schema `quality`, in the list of `PlatformConfiguration`) and `-adapter-api`; add them to `pom.xml`, the Enforcer rule, the ArchUnit rules and the module table of the root `AGENTS.md`; and verify with `./mvnw clean test -pl asf-architecture-tests -am`
- [x] 4.3 Add the `Verification` aggregate (pending, running with lease, passed, failed, broken, withdrawn; at most 3 attempts), its request, claim, finish and withdraw use cases, `check-report@1.0.0`, and `StageVerified` written with the result and the artifact in one transaction; and verify with handler and persistence tests that a repeated request creates one, that an expired lease is claimed again, and that a withdrawn one publishes nothing
- [x] 4.4 Evaluate `fail-on` against the findings of the agent's report, without a sandbox; and verify with a test that `done` with a finding of high severity fails (spec: Agent passes a severe finding)
- [x] 4.5 Add `VerificationSweep` to the control plane with its own executor, a fixed rate and `asf.verification.parallelism`; and verify with a test that a check that hangs delays neither the outbox relay nor a second verification
- [x] 4.6 Connect the orchestrator: `stageSucceeded` requests the verification, `stageVerified` goes on, `cancelled` and `pullRequestMerged` withdraw; change `dbos.application.version`; map the new event in `AuditEvents`; and verify in `DeliveryWorkflowTest` repeats, a pause and a cancel during a verification, and in `FirstSliceTest` a definition with `exit`
- [x] 4.7 Include `check-report` in `StageReports.history` but not in `reports`; and verify with a claim test that the next run gets it as `factory-checks` with `defects_found`

## 5. Rules, tests and acceptance

- [x] 5.1 Add `config/quality.yaml` with its reader and startup checks (`ASF_QUALITY_FILE`); and verify in a `QualityFileTest` like `RiskFileTest` that an unknown key, an invalid pattern and a missing file stop the start with file and rule
- [x] 5.2 Add the check `tests` on the patch: deleted files, removed tests, removed assertions, new disabling markers, moved lines left out, compared with the base and with the change set of the previous round of the stage (new method in `StageResults`); and verify each scenario of "Weakened tests are flagged" except coverage with a unit test on real `git diff` output
- [x] 5.3 Add fingerprints and `AcceptFindingCommand` with `quality.accepted_finding`, `FindingAccepted` in the audit journal, and `asf-quality-rest-api` with `GET /work-items/{id}/verifications` and `POST /work-items/{id}/accepted-findings`, with rules in `SecurityConfiguration` and rows in the table of `FirstSliceTest`; and verify each scenario of "False positives can be accepted"
- [x] 5.4 Give governance and change delivery `VerificationRecords`: findings in `Evidence` and in `PullRequestDescription`, disarmed like the words of agents; and verify in their tests that open and accepted findings show, and that a gate stored before still reads

## 6. Scanners

- [x] 6.1 Add `purpose` to `SandboxSpec` (`WORK` when absent) and `ASF_SANDBOX_SCANNER_IMAGE` and `asf.sandbox.scanner-egress` to execution; reject `SCAN` without an image with a reason that names the setting, and allow `SCAN` to the control plane only; and verify in `SandboxServiceTest`, `SecurityConfigurationTest` and `SandboxIT` that a scan uses that image and ignores the `egress` of the repository
- [x] 6.2 Create `asf-quality-scanner` (plain Java, under the Enforcer rule): run the tools on a copy without their ignore and settings files, read `pom.xml` (no external entities) and `package-lock.json` of base and change, write the versioned JSON document, and report each tool that failed; and verify with unit tests on recorded outputs of the tools, and that a failed tool is never an empty result
- [x] 6.3 Choose the Opengrep rule sets and check their licences; add the image `asf/scanner` to `deploy/Containerfile` and `build.sh` with pinned versions and checksums and the vulnerability data; and verify in a new `ScannerIT` against the real image, without network: a planted credential with `gitleaks:allow` and a `.gitleaksignore`, an unsafe line with `nosem`, a vulnerable package, and that the credential's value is not in the output
- [x] 6.4 Run the scan from the verification, validate the document strictly, and apply the policy (added lines only, severities, registries, licences, age of the data, accepted findings); retry unavailable sandboxes, and break on failed tools and cut output; and verify with handler tests each scenario of "The factory runs the checks itself", "Checks that did not run are not passed" and "New dependencies are flagged"

## 7. Coverage

- [x] 7.1 Add `SandboxApi.readFile` (relative path inside the workspace, raw, limited, control plane only) with its endpoint and client; and verify in `SandboxServiceTest` and `SandboxIT` a file of more than 2 MB, a missing one, a path that leaves the workspace, and the limit
- [x] 7.2 Read `coverage` of `config/repositories.yaml` in the control plane, and do not start when the workflow for new work has `min-coverage` and a repository has no `coverage`; and verify in startup tests that the message names the repository
- [x] 7.3 Measure in a fresh sandbox of the repository, read JaCoCo and LCOV reports, compute the changed files, and keep the total of the base commit in `quality.coverage_baseline`; and verify with tests both formats, the measured and required value in the result, a lower total as a finding, a build that fails or takes too long as broken, and that the base is measured once

## 8. Turn it on

- [x] 8.1 Ship `config/workflows/simple-1.2.0.yaml`, let `FakeClaude` play the Reviewer and the Security agent, and give `Factory` a small stub image that writes the scanner's document; and verify that `DeliveryIT`, `PullRequestIT`, `ContainmentIT`, `ObservabilityIT`, `WorkflowVersionsIT` and `RecoveryIT` (`./mvnw clean verify -Precovery`) pass with it
- [x] 8.2 Verify in a new `VerificationIT`: a finding of the Reviewer that the Coder corrects; a Reviewer that edits files and leaves the digest unchanged; a credential that opens no pull request; its acceptance by `security`, refused to the requester; and a control plane killed during a check
- [x] 8.3 Describe in the README the new stages, `exit`, `config/quality.yaml`, `coverage`, accepting a finding, the scanner image, how to renew its data, what `scanner-egress` discloses, the upgrade and the way back; update `docs/requirements/project-structure-and-modules.md` ("First slice") and the workflow paragraph of the root `AGENTS.md`; and verify that the examples parse with the readers of the control plane
- [x] 8.4 Add `asf/scanner` to the deployment and to `UpgradeIT`; and verify that a work item that started with `simple@1.1.0` before the upgrade finishes without checks
- [x] 8.5 **(owner)** Run `SmokeIT` with the real Claude API, which is billed, and verify that the demo intent passes all four stages; note its cost against the default budgets in the README

## Workflow follow-up

- Archive the change after review.
