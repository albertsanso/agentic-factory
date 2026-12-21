# Proposal

## Why

Only a Coder and a Tester exist. Nobody reviews readability, conventions or security, and nothing notices when an agent deletes or weakens a test to get a green build.

## What Changes

- Add a Reviewer and a Security agent with structured findings. What they do in their sandbox is never collected, so they cannot change what they judge.
- Run SAST, secret, dependency and licence scans on the change, in a sandbox of their own and not through an agent.
- Detect weakened tests and new dependencies.
- Hold a stage until its exit criteria are met: no finding from a severity on, and, where a repository says how to measure it, a minimum coverage. Unmet criteria return the work to the Coder like defects do.
- Let an approver with the role `security` accept a finding of a scan that is a false positive, with a reason that is recorded.
- Ship the workflow `simple@1.2.0`: `implement`, `test` with the checks, `review`, `security` with the gate.

## Capabilities

### New Capabilities

- `change-verification`: review and security findings on a change, the checks that the factory runs itself, and the exit criteria that hold a stage

### Modified Capabilities

- `workflow-definitions`: stages can have exit criteria, and the shipped process has a review and a security stage
- `agent-registry`: an agent version can be limited so that its changes are discarded
- `rework-loop`: unmet exit criteria count as defects
- `human-gates`: the evidence of a gate holds the open findings
- `change-delivery`: a pull request lists the open findings

## Impact

- **Affected:** new context `asf-quality` (schema `quality`) and the image `asf/scanner`; `asf-project-workflow`, `asf-orchestrator`, `asf-agent-execution`, `asf-execution`, `asf-governance`, `asf-change-delivery`, `asf-platform-kernel`, the control plane; `config/agents/`, `config/artifact-types/`, `config/workflows/`, new `config/quality.yaml`, `config/repositories.yaml`; `deploy/`.
- **Cost:** every work item has at least two more runs, and a rework round repeats the stages after `implement`.
- **Operation:** the scanner image must be built before the new workflow is used; its vulnerability data ages with it.
- **Roadmap phase:** 2
- **Depends on:** `loop-back-failed-verification`, `store-artifacts`
