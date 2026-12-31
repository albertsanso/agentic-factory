# Proposal

## Why

Work covers one repository at a time. Fixing a vulnerability or updating a library everywhere (UC-05) means one intent per repository, one specification to approve for each, and no overview.

## What Changes

- An operator describes one change as a *campaign*: a title, instructions and acceptance criteria, and what makes a repository affected.
- The factory searches all configured repositories for an advisory, a dependency or a text, without a model. The operator confirms the list and picks the pilot.
- Starting the campaign approves its brief once. Each repository gets an ordinary work item, which starts after the specification stage and keeps every other stage, check and approval of its project. Projects that demand a specification of their own still get one.
- The other repositories start only once the pilot has ended well enough. Too many failures, or a used up budget, stop the campaign until a person resumes it.
- Limit the open work per project, and of the whole campaign.
- Show the state of every repository on one page.

Not included: codemods such as OpenRewrite, campaigns that start by themselves when an advisory appears, merging, messages in Slack.

## Capabilities

### New Capabilities

- `maintenance-campaigns`: one change across many repositories

### Modified Capabilities

- `intent-specification`: the approved brief of a campaign can take the place of a specification
- `audit-trail`: what people decide about campaigns, and the campaign of a change
- `web-portal`: pages for campaigns
- `factory-reporting`: running and stopped campaigns on the overview

## Impact

- **Affected:** `asf-work-management` (new aggregate, migration, API), `asf-quality` (search in a repository, new mode of `asf-scan`), `asf-orchestrator` (first stage), `asf-agent-execution` (brief as specification), `asf-governance` (provenance), `asf-control-plane-runtime`, `portal`. The scanner image must be built again.
- **Roadmap phase:** 3
- **Depends on:** `deliver-pull-requests`, `set-up-projects`, `add-run-budgets`
