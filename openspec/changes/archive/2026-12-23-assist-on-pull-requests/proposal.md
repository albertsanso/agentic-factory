# Proposal

## Why

Work starts only from an intent sent to the API, and ends as a change of the factory. Reviewing people's pull requests (UC-04), the low-risk use case that should earn trust first, is missing.

## What Changes

- Request the review of an open pull request through the API. Nothing starts a review by itself.
- Refuse pull requests from forks, closed ones, and those of the factory itself.
- Review the pull request with two agents, one for correctness and one for security, that cannot change it.
- Post one comment review on GitHub with the findings, the risk and suggested tests. It never approves, requests changes or merges.
- Review again on request, starting from the findings of the previous review.
- Let a workflow definition say that its result is a review and not a change, so that findings end the work normally and nothing is pushed.

Out of scope:

- starting reviews by label, by webhook or for every opened pull request;
- pull requests from forks;
- the factory's own scans (secrets, unsafe code, dependencies, weakened tests) in a review;
- answering replies to a review;
- test generation (`generate-tests`) and failed builds (`triage-builds`).

## Capabilities

### New Capabilities

- `pull-request-review`: reviewing pull requests written by people

### Modified Capabilities

- `workflow-definitions`: a definition can say that its result is a review; reviews start with the highest version of their own workflow
- `change-delivery`: work whose result is a review is not delivered
- `rework-loop`: findings of a review do not return to an implementation stage and do not block
- `audit-trail`: records who requested a review and when it was posted

## Impact

- **Affected:** `asf-work-management`, `asf-project-workflow`, `asf-orchestrator` (new workflow steps, so a new `dbos.application.version`), `asf-change-delivery` with a new table, `asf-governance` (journal), `asf-control-plane-runtime` (access rule), `config/workflows`, `config/agents`, `config/artifact-types`, README.
- **API:** a new endpoint to request a review; the review is readable with its work item. The GitHub App needs no new permission.
- **Roadmap phase:** 2
- **Depends on:** `deliver-pull-requests`, `follow-pull-requests`, `add-review-agents`
