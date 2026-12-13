# Proposal

## Why

The first gates will use rules built into the code. Security officers cannot read, test or change them without a release.

## What Changes

- Keep policies in versioned files and evaluate them with a policy engine.
- Test policies before they apply.

## Capabilities

### New Capabilities

- `policy-management`: versioned, testable policies

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-governance-adapter-opa`, `config/policies/`.
- **Roadmap phase:** 3
- **Depends on:** `add-risk-gates`
