# asf-work-management-rest-api

Public HTTP entry point of the factory.

## Contents

- `WorkItemController`: `POST /intents` (202 with `Location`), `GET /work-items/{id}`, `GET /repositories`, and `POST /work-items/{id}/answer`, `/retry`, `/cancel`, `/pause`, `/resume` (200, 404, 409 with the status; 400 for an empty answer). `GET` shows `inReview`; answers and retries of work in review are 409
- `POST /intents/similar` (`repository`, `text`; 200 with at most three open work items, best first; 400 and 503 as for an intent): stores nothing, and is a POST so that the text stays out of addresses
- `TaskController`: `GET /work-items/{id}/tasks`, in the order of the plan; an empty list without one, 404 for an unknown work item
- `WorkItemListController`: `GET /work-items` with `project` and `status` (repeatable), `repository`, `stage`, `started`, `before` and `limit`; its `next` is opaque
- `OverviewController`: `GET /overview`; `DeliveryFiguresController`: `GET /delivery-figures` and `GET /delivery-figures/work-items`; 400 names the parameter that is wrong. They filter by the projects of the caller, and a project that they may not see adds nothing
- `GET /work-items/{id}` also answers requester, time, kind, rework rounds, clarifications, `actions` and `stages`
- `POST /test-generations` (`repository`, `path`, optional `notes`; 202; 400, 409 or 503 with the reason)
- `POST /pull-request-reviews` (202; 400, 409 or 503 with the reason), and `pullRequest` of a work item that reviews one
- `CampaignController`: `GET /campaigns` and `/campaigns/{id}` (operators, auditors), and for operators `POST /campaigns`, `PUT /campaigns/{id}` and `/targets`, `POST /campaigns/{id}/{search,start,stop,resume,end,leave-out}`; a change names the `revision` (409 for another one)
- `RequirementController`: everything below `/projects/{key}/requirements`; `IterationController`: everything below `/projects/{key}/iterations`, and `GET /scope-approvals`; `PlanningAnswers`: from a refusal to 400, 404, 409 or 503 with `subject`

## Rules

- Reaches the domain only by pushing commands and queries.
- `repository` is a name from the configuration of the execution service, never a URL. An unknown one answers 400, and 503 when the names cannot be asked for.
- The requester of an intent is the authenticated caller, taken from `java.security.Principal`; `requester` in a body is ignored. The control plane decides who may call what, so this module has no Spring Security, and a new endpoint needs a rule there.
- What is below `/work-items/{id}` needs no check of the project here: `ProjectSeparation` of the control plane covers it. A new path that shows or changes work and is not below it must filter by itself, and `SeparationTest` fails until somebody says so. It covers what is below `/projects/{key}/` too.
- `GET /work-items/{id}/changes` lives in `asf-agent-execution-rest-api`.

- A changed answer needs its example in `portal/src/api/examples` changed too (`PortalExamplesTest`).

## Dependencies

- Uses: `asf-work-management-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
