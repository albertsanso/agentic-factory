# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. Each group leaves `./mvnw verify` green and can be merged alone.

## 1. Why a work item was blocked

- [x] 1.1 Let `Action.Block` name the agent roles whose rework rounds were used up, as in decision 4 of the design. Verify in `WorkflowInterpreterTest`: defects, unmet exit criteria and failed pull-request checks after the last round name the roles from the stage returned to up to the one that sent the work back; questions of the first stage, a failed stage and a check that could not run name none.
- [x] 1.2 Pass the roles through `WorkItemApi.block` and `blockInReview` into the nullable component `roundsUsedBy` of `WorkItemBlocked`. Verify in `WorkItemTest` that a repeated block records nothing again, in `OlderReleasesTest` that an event without the component is read, and in `AuditEventsTest` and `FactoryMetricsTest` that entry and labels stay as they are. Verify that the steps of `DeliveryWorkflow` keep their names and order.

## 2. Canaries give work to a version

- [x] 2.1 Add the aggregate `AgentCanary` with its events, the port `AgentCanaries` and the migration `V22__agent_canary.sql` (table, partial unique index, `agent_pin.canary`, `agent_pin.rounds_used_at`). Verify in `AgentCanaryTest` every transition of the design and that an ended canary refuses each of them, and against PostgreSQL that of two canaries of a role started at once one is refused.
- [x] 2.2 Move the rule of `ReleaseAgentVersionCommandHandler` into the domain service `ReleaseRule` without changing it, and add `StartCanaryCommand`, which uses it. Verify that `ReleaseAgentVersionCommandHandlerTest` passes unchanged, and in `StartCanaryCommandHandlerTest` each refusal with its reason: not evaluated, failed, no suite and no reason, unknown version, the released version, no repository, an unknown repository, a missing or non-positive limit, and a second canary, which names the running one.
- [x] 2.3 Let `RequestRunCommandHandler` give a canary the work of its repositories and note it on the pin. Verify in its handler test: a named and another repository, another role, a work item that had a pin before the canary started, rework after the canary ended, and that trials and proposals ignore canaries.
- [x] 2.4 Add `WithdrawCanaryCommand`, and let a release of the canary's version end it in the same transaction. Verify against PostgreSQL that a release whose canary fell back meanwhile is refused and stores nothing, that releasing another version leaves the canary running, and that withdrawing needs a reason.
- [x] 2.5 Add the endpoints of the design with their access rules, the version in canary in `GET /agents`, and `AgentCanaryStarted` and `AgentCanaryEnded` with their journal entries. Verify in `FirstSliceTest` the status of each answer, each role of the table and that services are refused; in `SeparationTest` that the operations are covered; and that `GET /agents` names no repository.
- [x] 2.6 Describe starting, reading, releasing and withdrawing a canary in the README, next to "Release a version". Say that a canary falls back by itself only from group 3 on, if this group is merged alone. Verify that `ReadmeChecksTest` passes.

## 3. Failing canaries fall back

- [x] 3.1 Mark the pins of the roles in `roundsUsedBy` with a subscription to `WorkItemBlocked`. Verify against PostgreSQL that a repeated event changes nothing, that roles not named stay unmarked, and that an event for a work item without pins is ignored.
- [x] 3.2 Compute the figures of a canary in one query, and return them with `GET /agents/{role}/canaries`. Verify against PostgreSQL each row of the table in decision 4: failures of the factory and cancelled runs, also in the cost; a work item with only such runs; several runs and tasks of one work item; a blocked work item that a person retried; other roles of the same work item; and work with the same version without the canary.
- [x] 3.2a Mark a failure whose agent answered `blocked` as a question (`RunResult.Failed.question`, `run.question`) and leave it out of the figures. Verify in `AgentTest` that the worker marks it and no other failure, in `OlderReleasesTest` that a result without the mark is read, and against PostgreSQL that such a run counts in no figure.
- [x] 3.3 Add `AgentCanary.judge`, `JudgeCanariesCommand`, `CanarySweep` and the settings `asf.canary.*` with environment variables, checked at startup. Verify in `AgentCanaryTest` each limit at and above its value, one work item below the minimum, that the record names limit and figures, and that limits stay those of the start; and against PostgreSQL that a sweep after a withdrawal changes nothing.
- [x] 3.4 Verify in a new `CanaryIT`, with `FakeClaude`, a role without a suite or the suite of `EvaluationIT`, and `min-work-items` of 2: work of the named repository gets the canary and other work the released version; a bad version falls back, new work gets the released version, and the work in progress finishes with the canary; a good one goes on until it is released, which ends it. Verify that it runs in a shard of `other-e2e`, and that it counts only sandboxes of its own.
- [x] 3.5 Describe the limits in the README: what counts and what does not, the table of chances, choosing repositories and `limitUsd`, questions of the Analyst, and the upgrade and going back. Update the root `AGENTS.md`, the paragraph on the agent registry in `docs/requirements/project-structure-and-modules.md`, and in `docs/requirements/portal-screens.md` move "Canaries among the things to act on" to `add-agent-console`. Verify that `ReadmeChecksTest` passes and that every variable, key and endpoint named exists.

## 4. Final check

- [x] 4.1 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
