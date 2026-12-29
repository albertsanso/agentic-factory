# asf-platform-kernel

Types that several contexts need in their contracts.

## Contents

- `DomainEvent`: marker for events published by the project that owns the state; not the `DomainEvent` of `commons-core`, which aggregates record
- `WorkItemId`, `RunId`: typed IDs
- `Patch`: a Git patch byte for byte, equal by content, whose `toString` gives the size only
- `PatchReader` and `ChangedFile`: the one strict reader of collected patches, with the added and removed lines and their numbers (`sameResult`: whether two patches leave a file the same, binary ones too), for governance and quality
- `PathPattern`: a pattern for repository paths, for the risk rules of governance and the test rules of quality
- `WorkflowRef`: one version of a workflow, written as `simple@1.0.0`
- `CanonicalJson`: JSON with sorted keys, so that equal values have equal digests; `ToolDigest`: what identifies the definition of an external tool, computed alike by the tool gateway and the control plane
- `Signatures`: redeems the confirmation by password of a signed decision, once, and names the subjects (`gate:`, `scope:`, `release:`); implemented by `asf-platform-portal`
- `RiskTier`: from 0 to 3, for governance, workflow definitions and agent execution
- `Severity` (of a finding), `QualityCheck` (`secrets`, `code`, `dependencies`, `tests`, `test-only`, `coverage-gain`): for workflow definitions and quality

## Rules

- No dependencies and no frameworks. Every `api` module depends on this one only.
- Add a type here only when two contexts would otherwise depend on each other.

## Dependencies

- Uses: nothing in this project
- Used by: `asf-agent-execution-api`, `asf-agent-execution-core`, `asf-execution-api`, `asf-execution-core`, `asf-llm-gateway-api`, `asf-llm-gateway-core`, `asf-platform-messaging`, `asf-project-workflow-api`, `asf-project-workflow-core`, `asf-tool-gateway-api`, `asf-tool-gateway-core`, `asf-work-management-api`, `asf-work-management-core`

## Tests

`./mvnw test -pl asf-platform/asf-platform-kernel` (`WorkflowRefTest`, `PatchTest`). The rest is covered by the tests of the modules that use it.
