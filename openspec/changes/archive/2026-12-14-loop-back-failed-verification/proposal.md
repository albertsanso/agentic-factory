# Proposal

## Why

When the Tester finds a defect, it reports that it is blocked and the work item stops. The overview asks for a bounded loop in which the Coder gets the findings and tries again.

## What Changes

- Tell a verification that found defects apart from an agent that cannot work.
- Return the work to the Coder with the findings and the tests that show them, for a limited number of rounds. The limit is part of the workflow definition; the built-in workflow allows 3.
- Escalate to a person when the rounds are used up. An answer or a retry runs the Tester again and allows the full number of rounds again.

Not included:

- Sending blocked work straight to the Coder. An answer or a retry still runs the blocked stage, as `work-item-recovery` requires; the Coder follows if the Tester still finds defects.
- Noticing when the Coder weakens a test to get past the Tester. That is `add-review-agents`.
- A limit on cost. That is `add-run-budgets`.

## Capabilities

### New Capabilities

- `rework-loop`: bounded rounds between implementation and verification

### Modified Capabilities

None.

## Impact

- **Affected:** `RunResult` and the HTTP contract of the workers, `StageOutput`, `Run` and its storage, a new event `DefectsFound`, the agents' output schema and prompt, `CompiledWorkflow`, `WorkflowInterpreter`, `DeliveryWorkflow`, `WorkflowStarter`, `WorkItem` and its storage (migration), `WorkItemApi`, the wiring in the control plane, `config/agents/*/prompt.md`, README.
- **Cost:** an intent whose defects are never solved takes up to 8 runs instead of 2 before a person is asked.
- **Roadmap phase:** 1
- **Depends on:** `resume-blocked-work-items` (done)
