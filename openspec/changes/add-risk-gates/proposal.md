# Proposal

## Why

Nothing assesses how risky a change is and no person is ever asked to approve. A change to authentication or CI files goes through the same two agents as a typo, and the work item is `DONE` without anybody having looked at it.

## What Changes

- Compute a risk tier from 0 to 3 from the collected changes after every stage that succeeds, by path and size rules in a new file `config/risk.yaml`. Ordinary code that no rule matches is tier 2.
- Let agents raise the tier with a reason, never lower it.
- Let a stage of a workflow definition have a gate: which approver roles must approve from which tier on, and where the work returns when a person requests changes.
- Hold the work item in the new status `AWAITING_APPROVAL` while a gate is open, until every required role approved or one of them requests changes.
- Reject decisions by the requester of the work. This cannot be switched off.
- Show the evidence for a decision, and keep it with who decided, when, and on which exact change.
- Give API users approver roles in the users file, and let them list the gates that they may decide.
- **BREAKING:** ship `simple@1.1.0`, which has a gate after `test`: a `code-owner` from tier 2 on, and also `security` at tier 3. New intents that change code then wait for a person. Whoever works alone needs a second API user as approver, and a second person for tier 3. Removing the file of 1.1.0 keeps the process without gates.

Not included:

- Enforcing that a workflow has gates. A definition without one, such as `simple@1.0.0`, asks nobody. A mandatory minimum comes with `set-up-projects` and `manage-policies-as-code`.
- Approver roles per repository or project (`set-up-projects`), messages to approvers (`add-chat-notifications`) and a screen (`add-web-portal`).
- Separation of duties for the authors of commits: until `deliver-pull-requests`, only agents author changes.
- Cryptographic signatures, or asking for credentials again on a decision (`sign-off-releases`). Every decision is made with a personal API token and recorded unchangeably.
- Keeping an unapproved patch from being downloaded: approvers need it to review.

## Capabilities

### New Capabilities

- `risk-assessment`: computing the risk tier of a change
- `human-gates`: pausing work for approval

### Modified Capabilities

- `workflow-definitions`: a stage can have a gate, gates are validated, and the shipped workflow has one
- `rework-loop`: rounds are counted again from a person's request for changes
- `work-item-recovery`: pausing, resuming and cancelling work that waits for approval
- `service-authentication`: API users can have approver roles, next to their role

## Impact

- **Affected:** `asf-governance` (risk and gates in all its modules, new `-adapter-api`); `WorkflowInterpreter` and `DeliveryWorkflow`; `WorkItem`; workflow definitions; `asf-agent-execution` (results for governance, the tier claimed by agents); the answer format of `Agent`; `RiskTier` in the kernel; `ApiUsers`, `SecurityConfiguration` and `scripts/identities.sh`; the end-to-end tests and the smoke test, which now have to approve.
- **API:** new endpoints under `/gates`, `/work-items/{id}/gates` and `/work-items/{id}/risk`; a new status; a header on `/work-items/{id}/changes`.
- **Upgrade:** the steps of a workflow change, so `dbos.application.version` does too. The control plane must be upgraded before the agent workers.
- **Roadmap phase:** 1
- **Depends on:** `configure-workflows`, `resume-blocked-work-items`, `authenticate-services` (all done)

## Decisions of the owner

Made on 2026-12-15:

- Tier 3 needs a code owner and security, two different people, as in the overview. The mockup with one code owner is not followed.
- The separation of duties is always on, not a setting per gate.
- Ordinary code without a matching rule is tier 2.
