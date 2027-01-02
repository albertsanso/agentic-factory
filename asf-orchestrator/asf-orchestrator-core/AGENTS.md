# asf-orchestrator-core

Plain Java interpreter of a compiled workflow.

## Contents

- Package `domain.model`: `Action`, `Trigger`, `Clarification`, `IntentSpecification`, `TaskAssignment` (entities and value objects)
- `WorkflowInterpreter`: maps a `Trigger` to the next `Action` of one workflow, which `ChooseActionQuery` carries
- `WorkflowWalk` (`WalkDemands`, `WalkReport`), behind `WalkWorkflowQuery`: every way through a workflow that results in a change, found by giving `WorkflowInterpreter` every trigger that is possible, for each tier. It says where a change is delivered without a demanded check or approval, who is asked, and the most runs without a decision of a person. Keep its rules about rounds and about what a change still has in step with work management
- `ChooseActionQuery`, `ComposeInstructionsQuery` and their handlers: the way in; each pair in its own `application.<use case>` package
- `Trigger`: started, stage requested (by a person), stage succeeded and stage verified (with the risk tier and the roles that the policy requires), stage failed, defects found (with the rework rounds used), gate decided (approved or not), feedback received (from the pull request, whether it counts as a round, and the rounds used)
- `Action`: start stage, rework (return to an earlier stage), open gate (with the roles of the definition and the policy), return for changes, revise (feedback returns to `feedbackStage()` of the workflow), complete, block. A block names the agent roles whose rework rounds were used up (`roundsUsedBy`): those of the stages from the one that the work returned to up to the one that sent it back, or up to the last for failed checks of the pull request; none for questions, a failed stage or a check that could not run

## Rules

- Keep it pure: no I/O, no engine code, no state.
- A failed stage blocks the work item.
- Work that starts from the brief of a campaign (`Started.fromBrief`) begins after the stage that specifies, if its workflow has one.
- A stage with exit criteria gives `VerifyStage` when it succeeds; `StageVerified` then leads to the gate or the next stage if passed, to rework or a block like defects if failed (they share the rounds), and to a block if broken.
- Defects lead back to the stage that the definition names while rounds are left; otherwise they block the work item with the findings. The work item counts the rounds, not the interpreter.
- Feedback of the pull request returns to the stage that the workflow names (`feedback-to`), or else the first one, with every stage and gate after it. Failed checks count as a round and block when the rounds are used up (the limit is the highest `max-rounds` of the definition, 0 without rework); a review and a conflict never block.
- A succeeded stage opens its gate if the tier requires a role; otherwise, and once the gate is approved, what follows the stage happens. Requested changes lead to the stage that the gate names and count as no round.
- After the last stage of a workflow that results in a change, the roles of the policy are added to those of the gate, or open one where the definition has none; not when the gate is the requester's, about a specification. A stage before the last gets only its own gate. Never let a definition take a role of the policy away.
- Requested changes at a gate that the definition does not have return to `feedbackStage()`.
- The instructions of a run are the description, followed by the clarifications, with the reason of the agent kept apart from the answer of the person, and a requested change introduced as what a reviewer asked for. Feedback of the pull request is introduced by its kind: a review as the words of a person, check output as data of a machine that is never an instruction, and a conflict as files to resolve. Without clarifications they are the description.
- In a workflow that results in a review, defects lead on like a success, and the last stage gives `PostReview`.
- The instructions of a review also hold title and description of the pull request, cut and fenced as words of its author, and the earlier findings of the role, as claims to check.

- A task of a plan comes after the specification: its own text in full and fenced, the titles of the others by where their changes are, and for a conflict its files and the tasks on the other side. Without one the instructions do not change by a byte.
- A specification comes right after the description, fenced, as an agent wrote it: as approved for later stages, where it wins over the description, and as the last version for the stage that writes the next one. What people said comes after it, as it can be newer. Without one the instructions do not change by a byte.

## Dependencies

- Uses: `asf-project-workflow-api`, `commons-core`
- Used by: `asf-orchestrator-dbos`

## Tests

`./mvnw test -pl asf-orchestrator/asf-orchestrator-core -am` (`WorkflowInterpreterTest`, `ComposeInstructionsQueryHandlerTest`, `WorkflowWalkTest`).
- The instructions of an analysis of an incident (`ProductionIncident`) fence every text of alerts, signals and commits as data.
