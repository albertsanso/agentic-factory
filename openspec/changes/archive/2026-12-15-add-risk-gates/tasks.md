# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call.

The shipped `simple@1.1.0` comes last (5.1), so that the existing tests keep passing until then.

## 1. Risk tiers

- [x] 1.1 Add `RiskTier` to `asf-platform-kernel`; add `CodeChange.digest()` and the interface `StageResults` (changes, latest report per stage, highest risk claim, still empty) to `asf-agent-execution-api` with its query, handler and adapter; return `X-Change-Digest` from `GET /work-items/{id}/changes`; and verify with unit tests that another base commit or patch gives another digest, and in `FirstSliceTest` that the header equals the digest of the downloaded patch
- [x] 1.2 Read changed files from a patch in `asf-governance-core`, and verify with a test on patches made by a real `git diff` with the options of `SandboxService`: added, deleted, moved, empty and binary files, paths with spaces, quotes and non-ASCII characters, changed modes, symbolic links, content that looks like a header, and line counts; and that a truncated or foreign text is reported as unreadable
- [x] 1.3 Add the risk rules, their patterns and the assessment to `asf-governance-core`, and verify with unit tests every scenario of "Changes get a risk tier" and "The tier rests on what was collected", that `**/` matches no directory, that case is ignored, that a symbolic link under `docs/` gets the default tier, and that the reasons name rule and file
- [x] 1.4 Add `config/risk.yaml` and its reader in `asf-control-plane-runtime` with `ASF_RISK_FILE`, let `Factory` set it, and describe the file in the README; and verify with a new test that the shipped file gives the expected tier for one example path per rule, with `AGENTS.md` and `.github/README.md` at 3, and that an unknown key, a rule without paths, a wrong tier and a missing file stop the start with a message that names file and rule
- [x] 1.5 Store assessments under their run ID (`V2` of `governance`), add `GateApi.assess` with its command and `asf-governance-adapter-api`, add `GET /work-items/{id}/risk` with its access rule, and add the module to the POMs and both `AGENTS.md`; and verify in `FirstSliceTest` that a second assessment of the same run returns the first one, that the answer has tier, rules and files, and that it is 404 before the first assessment
- [x] 1.6 Let `stageSucceeded` of `DeliveryWorkflow` assess in a step and pass the tier in `Trigger.StageSucceeded`, and set `dbos.application.version` to `"4"`; and verify in `DeliveryWorkflowTest` that the tier is read before the decision and that a repeated workflow decides the same, and in `FirstSliceTest` that work under `simple@1.0.0` still ends `DONE` and shows a tier

## 2. Agents can raise the tier

- [x] 2.1 Carry an optional risk claim in `RunResult`, `RunOutcome`, the HTTP contract and the run table, and return the highest one in `StageResults`; and verify in `RunTest` and `FirstSliceTest` that a claim of an earlier run stays, that a report without one is accepted as from an older worker, and that failed runs claim nothing
- [x] 2.2 Let the assessment use the claim, and verify with unit tests that a higher claim raises the tier with its reason and a lower one changes nothing
- [x] 2.3 Add `risk_tier` and `risk_reason` to the answer format of `Agent` and explain them in `RULES` and both prompts, and adapt `FakeClaude`; and verify in `AgentTest` that a claim reaches the result, that `none` gives no claim, and that a claim without a reason is asked again

## 3. Gates in workflow definitions and work items

- [x] 3.1 Add the gate to `Stage` and its validation in `asf-project-workflow-core`, to `CompiledWorkflow`, `WorkflowFiles` and `V2` of `project_workflow`; and verify in `WorkflowCatalogueTest`, `WorkflowFilesTest` and `WorkflowPublicationTest` each invalid case of the spec, an unknown setting within `gate`, that a changed gate of a published version is refused, and that `simple@1.0.0` still equals its stored version; and in `WorkflowSerializationTest` that a workflow with a gate survives DBOS
- [x] 3.2 Add `OpenGate`, `ReturnForChanges` and `GateDecided` to `asf-orchestrator-core`, and verify in `WorkflowInterpreterTest`: roles per tier, no gate below the lowest tier or after defects, completion after a gate on the last stage, and the return to the stage that the gate names
- [x] 3.3 Add `AWAITING_APPROVAL`, `awaitApproval` and `requestChanges` to `WorkItem` and `WorkItemApi`, the requester to `WorkItemView`, the kind to `Clarification`, and the next migration of `work_management`; and verify in `WorkItemTest` each pause, resume, cancel, answer and retry of the delta spec in the new status, that rounds start again after requested changes, and that repeated and late calls change nothing, also after `DONE` and `BLOCKED`
- [x] 3.4 Introduce a requested change in the instructions as the words of a reviewer, and verify in `ComposeInstructionsQueryHandlerTest` that answers and requests appear in order, each with its own introduction, and that instructions without requests stay as they are

## 4. People decide

- [x] 4.1 Add the aggregate `Gate` with its events, port and `Approvers` to `asf-governance-core`, and the commands and queries to open, withdraw, decide, find and list; and verify with unit tests every scenario of `human-gates` about decisions, the evidence with each reason for attention, and that the list leaves out what the caller cannot decide
- [x] 4.2 Store gates, evidence and decisions (`V3` of `governance`), with the trigger that refuses changes to decisions, and publish both events; and verify in `FirstSliceTest` that two simultaneous last approvals record one `GateDecided`, that opening twice with one ID stores one gate, and that SQL updates and deletions of a decision fail
- [x] 4.3 Let `ApiUsers` read `approves` and implement `Approvers`, let `scripts/identities.sh add-user` take approver roles, and log the roles of the current workflow that nobody has; describe it in "Keys and users" of the README, including that working alone needs a second user; and verify in `ApiUsersTest` valid, empty and malformed roles and a file without them, that the script writes a file which the control plane accepts, and that the warning names workflow, stage and role
- [x] 4.4 Add the endpoints of the design to `asf-governance-rest-api` with rules in `SecurityConfiguration`, and describe them in the README with an example; and verify in `FirstSliceTest` over HTTP: each status code of the design, that a requester with the approver role and an operator without it get 403, that services are refused, and that the README example matches the answers
- [x] 4.5 Perform `OpenGate` and `ReturnForChanges` in `DeliveryWorkflow`, add the workflow `gateDecided` with its subscription, and withdraw gates in `cancelled`; and verify in `DeliveryWorkflowTest` the two-step opening with a cancel in between and each step repeated, and in `FirstSliceTest` with a workflow that has a gate: approval by one and by two roles, requested changes that reach the next run, cancel while waiting, and a decision during a pause

## 5. The shipped workflow asks people

- [x] 5.1 Add `config/workflows/simple-1.1.0.yaml`, give `Factory` a requester and two approvers, and let the end-to-end tests approve where a change is tier 2 or 3; and verify in `DeliveryIT` with real sandboxes: code waits for a code owner and is then `DONE`, a change of a CI file by a shell command needs both roles, documentation ends `DONE` without a person, and requested changes lead to another run of Coder and Tester and a new gate; and in `WorkflowVersionsIT` that work started with 1.0.0 finishes without a gate
- [x] 5.2 Add a restart of the control plane while a gate is open to `RecoveryIT`, and verify that the gate can be decided afterwards and the work goes on once
- [x] 5.3 Let `SmokeRun` approve the result after its checks, and verify that `SmokeRehearsalIT` passes; do not run `SmokeIT`
- [x] 5.4 Describe in the README how gates and tiers work: what a person sees and does, that the gate belongs after the last stage that changes code, how to work without gates, the variable `ASF_RISK_FILE`, the upgrade and going back; and verify that the workflow example is the shipped file and that no statement still says that work ends without a person
- [x] 5.5 Correct the planning documents: "First slice" and the governance modules in `docs/requirements/project-structure-and-modules.md`, the two rows about approvers and separation of duties in `docs/requirements/portal-screens.md`, which are now decided, the open question in `govern-tool-calls`, and in `deliver-pull-requests` that authors of commits may not approve; update the root `AGENTS.md`; and verify with `grep -rn "There are no gates\|only budgets"` that no document contradicts the change

## 6. Final check

- [x] 6.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass
- [x] 6.2 Start the previous release, leave one work item blocked, upgrade as the README describes and retry it, and verify that it finishes with `simple@1.0.0`; then go back as described and verify that a new intent is accepted
- [x] 6.3 **(owner)** Confirm the paths and tiers in `config/risk.yaml` and name the API users who are `code-owner` and `security`, and verify that the control plane starts without the warning about roles that nobody has
