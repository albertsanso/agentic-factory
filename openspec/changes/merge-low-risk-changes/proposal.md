# Proposal

## Why

Every change will need a person to merge it. For tiers 0 and 1 the overview wants the factory to merge on its own, once its results justify that.

## What Changes

- Merge changes of tiers 0 and 1 when all checks pass.
- Let people switch this off at once.
- Sample merged changes for human review.

## Capabilities

### New Capabilities

- `automatic-merge`: merging low-risk changes without a person

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-governance-core`, `asf-change-delivery`.
- **Roadmap phase:** 4
- **Depends on:** `deliver-pull-requests`, `follow-pull-requests`, `evaluate-agents`, `add-review-agents`, `record-audit-trail`
