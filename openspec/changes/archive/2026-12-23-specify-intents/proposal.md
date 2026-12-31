# Proposal

## Why

The text of an intent goes straight to the Coder. Nobody clarifies it or says how to tell that it is done, so a vague request leads to wrong code, and the requester sees the misunderstanding only in the pull request.

## What Changes

- Add an Analyst that asks when an intent is unclear, and otherwise writes a specification with acceptance criteria before any code is written.
- Let the requester approve the specification of their own intent, or ask for changes. This gate always opens, whatever the tier. Nobody else can decide it.
- **BREAKING**: the separation of duties gets one exception, for specifications. The requester still can never approve code.
- Give the approved specification to every later agent, and report for each acceptance criterion which tests cover it.
- Let a workflow definition name the stage to which feedback from the pull request returns, so that a failed check does not start the Analyst again.
- Ship this as `simple@2.0.0`. Work that has started keeps its version; reviews and requests for tests do not change.
- Show specifications in the API, the portal, the pull request and the provenance.

Out of scope:

- Duplicate intents: [detect-duplicate-intents](../2026-12-31-detect-duplicate-intents/proposal.md). They are found at intake, before any agent runs.
- Classifying intents by type: nothing uses the type yet.
- An Architect: the Analyst can add design notes, and `run-tasks-in-parallel` brings a Planner for larger work.
- Linking a specification to a requirement: `plan-iterations` introduces requirements.
- Approval of specifications by other roles, such as a product owner.

## Capabilities

### New Capabilities

- `intent-specification`: turning an intent into a specification that its requester approved, and following its criteria to the tests

### Modified Capabilities

- `human-gates`: gates about a specification, which only the requester decides
- `workflow-definitions`: the built-in approver `requester`, the stage to which feedback returns, and the shipped process
- `pull-request-follow-up`: feedback returns to the stage that the definition names
- `web-portal`: deciding about a specification, and showing it with its criteria

## Impact

- **Affected:** `asf-governance` (gates), `asf-project-workflow` (definitions), `asf-orchestrator` (feedback, instructions), `asf-agent-execution` (specification artifacts), `asf-change-delivery` (description of the pull request), `asf-control-plane-runtime`, `portal`, `config/agents`, `config/artifact-types`, `config/workflows`.
- **After the upgrade** every new intent waits for its requester once. Whoever submits intents from a script must also approve them, or keep `simple@1.2.0`.
- **Roadmap phase:** 3
- **Depends on:** `add-risk-gates`, `store-artifacts`, `add-agent-registry`, `add-web-portal`
