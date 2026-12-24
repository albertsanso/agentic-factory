# Proposal

## Why

The tier of a change follows from `config/risk.yaml`, and who must approve it from the workflow definition. The rules have no version, so nobody can say later which ones a decision followed. A change of the rules takes effect at the next restart, and nobody sees beforehand what it would let through. A workflow definition without a gate lets a change of tier 3 pass without a person.

## What Changes

- Keep the policy about changes in versioned files, `config/policies/<version>/`: the rules of the risk tiers, and the approver roles that each tier needs at least.
- Record with every assessment and gate the version that it followed.
- Test a version with its own examples before it is published, and compare it with the active one on those examples and on past work before it applies.
- Let only people with the approver role `security` activate a version, with a reason.
- Reject a version that breaks a mandatory rule, such as tier 3 for CI files.
- **BREAKING**: the approvals of the policy apply whatever the workflow says. Work that follows a definition without a gate, such as `simple@1.0.0`, now waits for people at the tiers that the policy names, also if it has started already.
- **BREAKING**: `config/risk.yaml` and `ASF_RISK_FILE` go. Their rules move to `config/policies/1.0.0/`.

Out of scope:

- OPA or another policy language. All rules today are path patterns and thresholds, which the control plane evaluates itself. The engine is behind a port, so that one can follow when a rule needs it.
- Rules on tool calls: they are versioned with each agent.
- Policies per project or risk class: [set-up-projects](../2026-12-24-set-up-projects/proposal.md).
- Screens in the portal. The API shows policies and activates them.

## Capabilities

### New Capabilities

- `policy-management`: versioned, testable policies about changes

### Modified Capabilities

- `risk-assessment`: tiers come from the active policy version, which each assessment names
- `human-gates`: the approvals that the policy requires, also without a gate in the definition
- `workflow-definitions`: a definition without a gate no longer means that nobody is asked
- `audit-trail`: activations are recorded, and the provenance names the policy version

## Impact

- **Affected:** `asf-governance` (all submodules except the client), `asf-orchestrator` (the floor of approvals), `asf-control-plane-runtime`, `config/policies/`, `deploy`. There is no `asf-governance-adapter-opa`.
- **After the upgrade** the shipped `simple@1.1.0` and later behave as before, because the shipped policy asks for the same roles as their gates.
- **Roadmap phase:** 3
- **Depends on:** `add-risk-gates`
