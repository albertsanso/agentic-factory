# Proposal

## Why

Raising the test coverage of a module (UC-07) is a low-risk use case that should earn trust early. Today it can only be asked for as an ordinary intent, which may also change product code, and nobody learns how much coverage was gained.

## What Changes

- Request tests for a path of a repository through the API. Nothing starts this work by itself.
- Refuse the request if the repository does not say how its coverage is measured.
- Write the tests with one agent, and judge them with a second one that cannot change them.
- Let the factory itself check that only test code changed and that the coverage rose. Unmet, the work returns to the first agent.
- Open a pull request with the tests and the coverage before and after.
- Report the defects that new tests show in the product code, without repairing them. A test that fails because of a defect is described and not delivered.
- Show the latest reports of the agents of a work item through the API, so that defects can also be read when there is no pull request.

Out of scope:

- scheduled requests, which UC-07 also names;
- the coverage of the requested path alone: the gain is that of the whole repository;
- a minimum gain, or a target to reach;
- starting work that repairs a reported defect.

## Capabilities

### New Capabilities

- `test-generation`: raising coverage with test-only changes

### Modified Capabilities

- `workflow-definitions`: requests for tests start with the highest version of their own workflow, which must hold them to test code
- `change-verification`: a stage can require that only test code changed, and that coverage rose
- `change-delivery`: the description of a pull request shows the measured coverage

## Impact

- **Affected:** `asf-project-workflow`, `asf-work-management`, `asf-quality`, `asf-agent-execution` (reading reports and the imported change), `asf-change-delivery` (description), `asf-control-plane-runtime`, `config/workflows`, `config/agents`, `config/quality.yaml`, README. The steps of the durable workflows do not change, and no database schema does.
- **API:** `POST /test-generations` and `GET /work-items/{id}/reports`. The GitHub App needs no new permission.
- **Configuration:** `ASF_TESTS_WORKFLOW`, and an optional key in `config/quality.yaml`. Existing files stay valid.
- **Roadmap phase:** 2
- **Depends on:** `assist-on-pull-requests` (workflows per kind of work), `deliver-pull-requests`, `add-review-agents`
