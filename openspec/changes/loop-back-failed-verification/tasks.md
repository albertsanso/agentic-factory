# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it.

## 1. A run can end with defects

- [x] 1.1 Add `RunOutcome.DefectsFound`, `RunStatus.DEFECTS_FOUND` and `DefectsFoundEvent` to `Run`, let `FinishRunCommandHandler` collect the changes for it, and verify with `RunTest` and `FinishRunCommandHandlerTest`: the run keeps findings and changes and records one event, a late report changes nothing, a lost sandbox leaves the run open, and a rejected patch fails it
- [x] 1.2 Add the event `DefectsFound` and `RunResult.DefectsFound` to the api, the endpoint `defects-found` with its client, and the mapping and event translation in the persistence module; include these runs in `findOutputs` and `findLatestChanges`; add `defectsFound` to `StageReport` and `StageOutput`; update the `AGENTS.md` of the changed modules and the event table in `docs/requirements/project-structure-and-modules.md`; and verify in `FirstSliceTest` that a run reported over HTTP is stored as `DEFECTS_FOUND` with its findings

## 2. The definition and the work item know rework

- [x] 2.1 Add the optional `Rework(stage, maxRounds)` to `Stage` with its validation in `CompiledWorkflow`, update the `AGENTS.md`, and verify with a new `CompiledWorkflowTest`, the first in `asf-project-workflow-api`, which needs the test dependency: an unknown, the same or a later stage and a limit below 1 are rejected
- [x] 2.2 Add `reworkRounds` and `rework` to `WorkItem`, reset the count in `retry`, add the migration `V6` and the mapping, and verify with `WorkItemTest`: a repeated call counts once and gives the same answer, a late one is ignored, a pause keeps the stage and the round, a cancelled item accepts nothing, and an answer and a retry set the count to 0
- [x] 2.3 Add `rework` to `WorkItemApi` with its command, handler, adapter and registration in `BusConfiguration`, add `reworkRounds` to `WorkItemDetails` and `WorkItemView`, update the `AGENTS.md` of the changed modules, and verify that `./mvnw verify -pl asf-control-plane-runtime -am` passes

## 3. Defects lead back to the Coder

- [x] 3.1 Add `Trigger.DefectsFound` and `Action.Rework` to the interpreter, let `DeliveryWorkflow` perform `Action.Rework` as its switch must be complete, update the `AGENTS.md`, and verify with `WorkflowInterpreterTest`: rework while rounds are left, block with the findings at the limit, and block with the findings in a stage without rework
- [x] 3.2 Add the workflow `defectsFound` to `DeliveryWorkflow`, its start in `WorkflowStarter` and the `Subscription`, set `Rework("implement", 3)` in `OrchestratorConfiguration`, update the `AGENTS.md`, and verify with `DeliveryWorkflowTest` that the round count is read in a step before the decision, that the run is requested only if `rework` allows it, and that a cancel in between stops it
- [x] 3.3 Verify in `FirstSliceTest`: findings start the `implement` stage with the reports of both agents, marked correctly, and its success starts `test` again; after the third round the item is blocked with the findings; an answer then runs `test`, and new defects run `implement` with the findings and the answer; a redelivered `DefectsFound` starts no second run; and defects found during a pause run `implement` only after resuming
- [x] 3.4 Remove "an answer to the Tester does not run the Coder again" from the README and describe rework rounds, their limit, what an answer does after them, and the order of the upgrade and the limits of going back; correct "Blocked work goes back to the same stage" in `docs/requirements/project-structure-and-modules.md`; and verify that no document still says that there is no way back to an earlier stage

## 4. Agents report defects

- [x] 4.1 Add `defects` to the output schema and the rules in `Agent`, show `defectsFound` in the tag of an earlier report, update the `AGENTS.md`, and verify with `AgentTest`: defects become `RunResult.DefectsFound`, blank findings are asked for again, and the prompt marks the report that found defects
- [x] 4.2 Change `config/agents/tester/prompt.md`: defects are reported as `defects` with location, consequence and the test that shows each one, `blocked` is only for work it cannot do, and earlier findings are checked again; change `config/agents/coder/prompt.md`: correct the defects of the latest report, do not delete or weaken the tests that show them, and argue in the report if a finding is wrong; and verify that the wording matches the outcomes in `Agent`
- [x] 4.3 Add a task to `FakeClaude` whose Coder first writes a defect and corrects it when it gets findings, and whose Tester adds a failing test and reports defects until it passes, and verify in a new case of `DeliveryIT` that the item is `DONE` after four runs, that the second Coder finds the test in its sandbox, and that the patch holds the correction and the test

## 5. Final check

- [x] 5.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass
