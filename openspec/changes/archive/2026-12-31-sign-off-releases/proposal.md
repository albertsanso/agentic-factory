# Proposal

## Why

`deliver-pull-requests` ends with a pull request. Nothing covers what follows it in the Standard and Regulated templates: collecting merged work into a release, signing it off and knowing that it was deployed. The [mockups](../../../docs/requirements/portal-screens.md) show these as a stage, a gate and an audit pack.

## What Changes

- **Releases.** A project collects what was merged since its last release under a version: one commit per repository, with everything between the two commits accounted for, also what people merged without the factory.
- **Held until complete.** The sign-off opens only when every acceptance criterion is covered by a passing test, the build of each commit passed, and every change is traced. A person can record how something was verified or why it is there; those who sign see it.
- **Sign-off.** Each approver role that the workflow names decides about exactly one content. Afterwards the factory tags the signed commits, and nothing else.
- **Signatures.** A workflow can ask for signed approvals at gates, for scopes of iterations and for releases. Signing takes the password again, in the portal.
- **Release notes.** A new agent words them from the list of changes that the factory computes. People edit them, and a release works without the agent.
- **Audit pack.** Where the workflow asks for it: traceability matrix, approvals, runs with agent versions and test reports, fixed by the sign-off.
- **Deployments.** The factory reads GitHub's deployment records, or is told over the API. Work items and requirements show in which release they reached production.
- **Templates.** `regulated@1.0.0`, and `standard@1.2.0`, which adds a release without a signature.

Not in this change: starting deployments, GitHub Releases, publishing the notes anywhere, cryptographic signatures that can be checked outside the factory, new agents for design and risk analysis, releases of the default project, hotfix releases from another branch, and deleting audit packs.

## Capabilities

### New Capabilities

- `release-management`: preparing, approving and recording releases

### Modified Capabilities

- `human-gates`: gates that need a signature
- `service-authentication`: confirming a signature with the password
- `iteration-planning`: scopes that need a signature
- `workflow-definitions`: settings for signatures and releases, and the two shipped versions
- `workflow-authoring`: these settings in the editor, and what counts as less control
- `project-setup`: approvers of releases, and people who can sign
- `requirements-management`: requirements that reached production
- `change-delivery`: a separate credential for reading deployments, and tags of signed releases
- `audit-trail`: signatures, releases and deployments
- `notifications`: who is told about a release, and signatures from chat
- `factory-reporting`: time to production, and releases among the pending decisions
- `web-portal`: signing, and the pages of releases

## Impact

- **Affected:** `asf-change-delivery` (release, deployment, tags), `asf-governance` (signed gates, provenance for packs), `asf-work-management` (signed scopes, deployed requirements, figure), `asf-project-workflow`, `asf-agent-execution`, `asf-platform-portal` (confirming a signature), `asf-channels`, `asf-control-plane-runtime`, `portal`; `config/workflows`, `config/agents`, `config/artifact-types`, `config/repositories.yaml`.
- **New:** everything below `/projects/{key}/releases`, `GET /release-approvals`, `POST /signatures`.
- **New permission, optional.** *Deployments: read-only* for the GitHub App. Without it deployments are reported over the API.
- **Cost:** one agent run for each draft of release notes that a person asks for.
- **Roadmap phase:** 3
- **Depends on:** `deliver-pull-requests`, `add-risk-gates`, `plan-iterations`, `record-audit-trail`, `add-web-portal`
- **Boundary:** Checking production after the deployment belongs to `respond-to-incidents`, and with it the status *verified* of a requirement.

## Decided

By the project owner on 2026-12-29:

- **The factory tags and observes.** The team's CI/CD deploys on the tag. The factory never starts a deployment.
- **Signing means entering the password again.** It works only in the portal, not with an API token and not from Slack.
- **The Regulated template uses the agents that exist**: specify, plan, implement, test, review and security, then a release. The specification, the scope of an iteration, every change and the release are signed.
- **An agent drafts the release notes, and people edit them.**

Proposed in the design, to be confirmed with this plan:

- **Work is done at its merge**, as today. A release collects done work; no work item waits for one.
- **A release belongs to a project**, with one commit for each of its repositories.
- **Audit packs are kept for good.** Nothing deletes them.
- **Evidence by a person can replace a missing test.** Without it, a criterion that no test can cover would hold every later release, as merged work cannot be taken out of one.
