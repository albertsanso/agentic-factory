# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. Each group leaves `./mvnw verify` green and can be merged alone: nothing changes for new work until group 7 ships `simple@2.0.0`, after the portal can show a specification.

## 1. Feedback names its stage

- [x] 1.1 Add the optional `feedback-to` to the definition, its file, its table and `CompiledWorkflow.feedbackStage()`. Verify in `WorkflowFilesTest`, `WorkflowCatalogueTest` and `WorkflowPublicationTest`:
  - an unknown stage and a definition of a review with the setting stop the start, naming file and setting;
  - definitions published before are unchanged and return to their first stage.
- [x] 1.2 Use it in `WorkflowInterpreter` and for the blocked stage in `feedbackReceived`. Verify in their tests that failed checks, reviews and conflicts return to the named stage, that a work item whose rounds are used up is blocked there, and that the steps of the durable workflow are the same as before.

## 2. The specification as an artifact

- [x] 2.1 Add `specification@1.0.0` and the rules that its schema cannot express. Verify in `FinishRunCommandHandlerTest` that a specification without criteria, with a blank text or with a repeated ID fails the run and stores nothing, and that a repeated report stores one version.
- [x] 2.2 Add `specifications` to `StageResults`, and the type to the run history of the provenance. Verify that versions are numbered in order, that earlier ones stay, and that the provenance names each with its run.

## 3. Gates about a specification

- [x] 3.1 Add the subject to `Gate`, its table and `OpenGateCommandHandler`, and the refusal `ONLY_REQUESTER`. Verify in `GateTest` and the handler tests:
  - only the requester decides about a specification; an operator and a code owner are refused;
  - the requester is refused for a change, also if the gate asks for the role `requester`;
  - a decision that names another version is refused;
  - existing rows are gates about a change.
- [x] 3.2 Show the subject in the answers about gates, and list a specification gate to its requester only. Verify in `FirstSliceTest` for each role, with `decidable` following the decision.
- [x] 3.3 Reserve `requester` as a built-in approver: the rules of the design for definitions, agent versions and `ASF_USERS_FILE`. Verify in startup tests that each violation names the file and the stage or user, and that the warning about roles that nobody has leaves it out.

## 4. Later agents get it

- [x] 4.1 Add the specification to `ComposeInstructionsQuery` and read it in `requestRun`. Verify:
  - later stages get the latest version only, with its IDs and as approved;
  - the specification stage gets its last version with the comment;
  - text that looks like the end of the fence stays inside;
  - without a specification the instructions are the same as before, byte for byte.

## 5. Criteria and tests

- [x] 5.1 Add `report@4.0.0` and `CriteriaCoverage`, and add the criteria to the text of a report. Verify covered, not covered, not reported, unknown IDs, and a Tester that produces `report@1.0.0`.
- [x] 5.2 Add the coverage to the evidence of gates about a change and the section `Specification` to `PullRequestDescription`. Verify that an open criterion needs attention and holds nothing, that mentions and closing keywords in criteria have no effect, and that the description of work without a specification is unchanged.
- [x] 5.3 Add `GET /work-items/{id}/specifications` with its access rule. Verify in `FirstSliceTest` every version with its approval, two versions with the same text, an empty list, 404 for an unknown work item, and the access of each role.

## 6. The portal

- [x] 6.1 Show the specification at its gate: the intent, criteria, assumptions, the earlier comment and the difference to the version before. Verify in the tests of the page that a version that cannot be loaded, or is another one than that of the gate, offers no decision, and that a gate about a change looks as before.
- [x] 6.2 Add the specification to the page of a work item, with its approval and the coverage of each criterion. Verify the states not tested yet, covered, not covered and not reported, and that work without the stage shows no section.

## 7. Turn it on

- [x] 7.1 Write `config/agents/analyst/1.0.0` and `config/agents/tester/1.3.0`, with the rules on tool output and repository context of the other agents, and the exception for questions in the rules of the worker. Verify in `AgentFilesTest` and `AgentPublicationTest` that both are published and only the Analyst is released.
- [x] 7.2 Ship `config/workflows/simple-2.0.0.yaml`. Let the end-to-end tests that are not about specifications keep `simple@1.2.0` through a workflow directory of their own, and teach `FakeClaude` the Analyst and `report@4.0.0`. Verify that the existing end-to-end tests pass with unchanged expectations.
- [x] 7.3 Add `SpecificationIT` with real sandboxes and the fake GitHub. Verify:
  - an unclear intent is blocked with its questions, and the answer leads to a specification;
  - a comment leads to a second version, and the Coder gets that one only;
  - no Coder runs before the approval, and an operator cannot give it;
  - files that the Analyst writes are not in the change;
  - a failed check of the pull request starts the Coder and opens no gate about the specification;
  - the pull request shows the criteria with their tests.
- [ ] 7.4 Extend `UpgradeIT`. Verify that work on `simple@1.2.0` finishes without an Analyst, and that new work starts with one.
- [x] 7.5 Describe specifications in the README: asking, approving, criteria, `feedback-to`, `requester`, intents from scripts, keeping `simple@1.2.0`, the upgrade with the release of the Tester, and going back. Update the root `AGENTS.md`, "First slice" in `docs/requirements/project-structure-and-modules.md` and the rows about gates, separation of duties and specifications in `docs/requirements/portal-screens.md`. Verify that `ReadmeChecksTest` passes.
- [x] 7.6 Extend `PortalIT` with an intent that is submitted, approved and tested in the browser. Verify with `scripts/verify.sh portal`, keyboard and narrow screen included.

## 8. Final check

- [ ] 8.1 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [ ] 8.2 **(owner)** Submit one vague and one clear intent for a real repository with real Claude, which is billed. Verify that the questions are worth answering and the criteria worth approving, and note the cost in the README.

## Workflow follow-up

- Archive `add-web-portal` before this change, as both change the requirements about gates.
- Archive the change after review, and run `python3 openspec/roadmap.py`.
