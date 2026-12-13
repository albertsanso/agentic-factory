# Proposal

## Why

Nothing assesses how risky a change is and no person is ever asked to approve. A change to authentication or CI files goes through the same two agents as a typo.

## What Changes

- Compute a risk tier from the changed paths, size and type.
- Open gates that wait for a human decision.
- Enforce that authors do not approve their own work.
- Show the evidence for a decision, and record signed approvals.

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

- Who approves which tier? The overview asks for a code owner and security at tier 3; the approvals screen of the [mockups](../../../docs/requirements/portal-screens.md) has one code owner sign.
- Is the separation of duties always on? The spec says yes. The mockups turn it off for the Standard template at tier 2 and make it a setting per gate.
