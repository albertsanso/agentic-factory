# Proposal

## Why

When the Tester finds a defect, it reports that it is blocked and the work item stops. The overview asks for a bounded loop in which the Coder gets the findings and tries again.

## What Changes

- Tell a verification that failed apart from an agent that cannot work.
- Return the work to the Coder with the findings, for a limited number of rounds.
- Escalate to a person when the rounds are used up.

## Capabilities

### New Capabilities

- `rework-loop`: bounded rounds between implementation and verification

### Modified Capabilities

None.

## Impact

- **Affected:** `RunResult`, the agents' output schema, `WorkflowInterpreter`, `config/agents/tester/prompt.md`.
- **Roadmap phase:** 1
- **Depends on:** `resume-blocked-work-items`
