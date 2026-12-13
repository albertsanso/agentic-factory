# Proposal

## Why

Nothing assesses how risky a change is and no person is ever asked to approve. A change to authentication or CI files goes through the same two agents as a typo.

## What Changes

- Compute a risk tier from the changed paths, size and type.
- Open gates that wait for a human decision.
- Enforce that authors do not approve their own work.

## Capabilities

### New Capabilities

- `risk-assessment`: computing the risk tier of a change
- `human-gates`: pausing work for approval

### Modified Capabilities

None.

## Impact

- **Affected:** New `asf-governance` modules; `WorkflowInterpreter`, `DeliveryWorkflow`.
- **Roadmap phase:** 1
- **Depends on:** `configure-workflows`, `resume-blocked-work-items`

## Open Questions

- Who approves which tier?
