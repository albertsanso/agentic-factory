# Proposal

## Why

The factory reads the failed checks of its own pull requests only, and a flaky failure there costs a rework round: an agent looks for a defect that does not exist. People get no help with failed builds of the main branch or of their own pull requests (UC-03).

## What Changes

- **Flaky or broken.** For a repository that opts in, the factory runs the failed jobs of a build again, once, for the same commit. A build that then passes is flaky.
- **No round for a flaky failure.** On pull requests of the factory, a failure that does not repeat returns nothing to the agents.
- **Main branch.** For a repository that opts in, the factory watches the base branch. When it breaks, an agent diagnoses the failure, once until the branch passes again, and the diagnosis is a comment on the failed commit.
- **Pull requests of people.** A requester or operator asks for the diagnosis of a failed build over the API. It is a comment review on the pull request.
- **Diagnosis only.** It names the probable cause, the evidence, the commits to suspect and a suggested fix. Nothing is changed, pushed or approved.
- **New permission, optional.** Running jobs again needs *Actions: read and write* for the GitHub App. Without it everything else works.

Not in this change: repairing builds (a person can submit the suggested fix as an intent), switching flaky tests off, opening issues, builds outside GitHub Actions being run again, and pull requests from forks.

## Capabilities

### New Capabilities

- `build-triage`: telling flaky builds from broken ones, and explaining broken ones

### Modified Capabilities

- `pull-request-follow-up`: a failure is repeated before it returns to the agents, if the repository allows it
- `change-delivery`: a separate credential for running jobs again
- `workflow-definitions`: a definition can result in a diagnosis, and one is configured for diagnoses
- `audit-trail`: requested, started and posted diagnoses, and repeated builds
- `notifications`: who is told about a broken base branch
- `web-portal`: what the page of a diagnosis shows

## Impact

- **Affected:** `asf-change-delivery`, `asf-work-management`, `asf-project-workflow`, `asf-agent-execution`, `asf-orchestrator`, `asf-channels`, `asf-control-plane-runtime`, `portal`; `config/workflows`, `config/agents`, `config/artifact-types`, `config/repositories.yaml`.
- **New:** `POST /build-diagnoses`, `GET /work-items/{id}/diagnosis`, `GET /build-failures`, `ASF_DIAGNOSIS_WORKFLOW`.
- **Cost:** one agent run for each time the watched branch breaks, and one for each request. A repeated build uses minutes of GitHub Actions.
- **Roadmap phase:** 2
- **Depends on:** `assist-on-pull-requests` (work that ends without a change), `follow-pull-requests`
