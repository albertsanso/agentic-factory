# asf-governance-rest-api

HTTP side of budgets, risk, policies and gates.

## Contents

- `BudgetController`: `POST /runs/{id}/budget-checks`, `GET` and `PUT /work-items/{id}/budget`, `GET /runs/{id}/budget` (operators and auditors)
- `RiskController`: `GET /work-items/{id}/risk`; 404 before the first assessment
- `GateController`: `GET /gates`, `GET /gates/{id}`, `GET /work-items/{id}/gates`, `POST /gates/{id}/approve` and `/request-changes`; `decidable` of a gate is about the caller

- `PolicyController`: `GET /policies`, `GET /policies/{version}`, `GET /policies/{version}/comparison`, `GET` and `POST /policy-activations`
- `SpecificationController`: `GET /work-items/{id}/specifications`; empty for work without any, 404 for an unknown work item

## Rules

- Reaches the domain only by pushing commands and queries.
- The decider is the authenticated caller. Who may decide is up to the domain; a controller never passes roles.
- A refused decision answers 403 (also for an author of the change and for an unknown login), 404 or 409 with the case in the problem detail; a missing field 400. The README shows the answers, and `FirstSliceTest` compares their shape.
- An activation answers 400 for a missing field, 403 without the approver role `security`, 404 for an unknown version and 409 for every other refusal, from `PolicyRejection`.
- `policyVersion` of a risk and a gate is null if it is not known, and `riskClass` of a risk if the project had none.
- `workItems` of a comparison is empty for those who may only know `differingWorkItems`.
- An unknown run or work item answers 404, an amount that is missing or not above zero 400.
- The answer of a budget check also names the model and effort of the run, from `RunModels` of agent execution, so that the LLM gateway asks once.
- Change the check together with `asf-governance-client`.

## Dependencies

- Uses: `asf-agent-execution-api`, `asf-governance-api`, `asf-governance-core`, `commons-core`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
