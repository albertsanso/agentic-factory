# Proposal

## Why

The only interface is REST. Whoever wants to know what waits for them, why work is blocked or what a change looks like has to compose `curl` calls with IDs they must already know, as the API lists no work items. Approvers decide about changes that they read as raw patches.

## What Changes

- Add a web portal that the control plane serves under `/portal`: a list of work items, the page of a work item and the approvals, after screens 05 and 07 of the [mockups](../../../docs/requirements/portal-screens.md).
- Let people submit intents, answer, retry, pause, resume and cancel work, and decide at gates there.
- Sign people in through a login screen with their existing API token. The browser then holds a session, not the token.
- Add what the API lacks for this: a list of work items with filters, the position of a work item in its workflow, its questions and answers, the actions it allows now, and why a person may not decide a gate.
- List a gate only to people whose decision would be accepted. Today it is also listed to people who committed to the change, whose decision is then refused.
- Link pull requests to the page of their work item when the portal is served.
- Set the navigation, components and conventions that the later screens share. Each of those belongs to the change that delivers its content.

## Out of Scope

- Sign-in with an identity provider. Users, roles and tokens stay in the users file.
- What has no data yet: specification and acceptance criteria (`specify-intents`), signatures, releases and deployments (`sign-off-releases`), projects (`set-up-projects`). Until projects exist, work is filtered by repository. All gates approve a change today, so a filter by kind comes with the second kind.
- Accepting findings, changing budgets, replaying events, and asking for reviews or tests: these stay in the API. The page of blocked work says so where one of them is the way on.
- Transcripts and the steps of a run: `trace-agent-runs`.
- An IDE plugin.

## Capabilities

### New Capabilities

- `web-portal`: web interface for requesters, approvers, operators and auditors

### Modified Capabilities

- `service-authentication`: a session, started with an API token, identifies a user too
- `human-gates`: the list of open gates leaves out those whose decision would be refused because of a commit, and a gate says why somebody may not decide it

## Impact

- **Affected:** A new npm project `portal/` (React, TypeScript, Vite) outside the Maven build; a new module `asf-platform-portal`; `asf-platform-web`; `asf-work-management` (core, persistence, rest-api); batch lookups in the `api` of `asf-governance` and `asf-agent-execution`; `asf-governance` (gates); the link in `asf-change-delivery`; `asf-control-plane-runtime`; `deploy/`, `scripts/verify.sh` and CI. Workflows and `dbos.application.version` do not change.
- **New to build:** Node and npm, only for the portal. The Java build and its tests run without them.
- **Roadmap phase:** 3
- **Depends on:** `authenticate-services`, `add-risk-gates`, `resume-blocked-work-items`, `meter-model-usage`
- **Decided:** People sign in with their API token on a login screen. An identity provider would be a change of its own.
- **Decided:** The portal is written in TypeScript with React.
