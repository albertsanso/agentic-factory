# Proposal

## Why

`deliver-pull-requests` ends with a pull request. Nothing covers the steps that follow it in the Standard and Regulated templates: collecting merged work into a release, signing it off and knowing that it was deployed. The [mockups](../../../docs/requirements/portal-screens.md) show them as a stage, a gate and an audit pack.

## What Changes

- Collect merged work items of a project in a numbered release.
- Require the sign-off of every named approver before the release continues.
- Produce release notes and, where the template asks for it, an audit pack.
- Ship the Regulated template, whose gates need signatures and which ends with a release.
- Record the deployment for the work items of the release.

## Capabilities

### New Capabilities

- `release-management`: preparing, approving and recording releases

### Modified Capabilities

None.

## Impact

- **Affected:** `asf-change-delivery` (release, deployment), Release agent in `config/agents/`, release gate, the web portal.
- **Roadmap phase:** 3
- **Depends on:** `deliver-pull-requests`, `add-risk-gates`, `plan-iterations`, `record-audit-trail`, `add-web-portal`
- **Boundary:** Checking production after the deployment belongs to `respond-to-incidents`.

## Open Questions

- How many stages and which signatures does the Regulated template have? Its card says 12 stages, all signed; the workflow editor shows 10, of which 3 are signed. (From `set-up-projects`, which ships Simple and Standard.)
- Does the factory start the deployment in the team's CI/CD, or only learn about it?
- Does every work item of the Standard template wait for a release, or is each merge one?
- How long must audit packs be kept?
