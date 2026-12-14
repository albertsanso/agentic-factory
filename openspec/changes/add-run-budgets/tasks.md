# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes.

## 1. Agent execution reports the cost

- [x] 1.1 Add `RunCosts` to `asf-agent-execution-api`, `FindRunCostQuery` and `FindWorkItemCostQuery` with their handlers and the sums in `ModelCallRepository`, `RunCostsAdapter` in `asf-agent-execution-adapter-api`, and the registration in `BusConfiguration` and `ContextConfiguration`; and verify in `FirstSliceTest`: the cost of a run includes all its attempts, that of a work item all its runs, a missing price makes the cost incomplete, a run without calls costs nothing, and an unknown run gives no answer

## 2. Governance owns budgets

- [x] 2.1 Create `asf-governance` with `api` and `core`, add both to the POMs and to the module table in the root `AGENTS.md`, and write their `AGENTS.md`; add `BudgetGuard` and `BudgetExceeded` to the api, and `Budget`, its event, `BudgetRepository` and `CheckBudgetCommand` to the core; and verify with new `BudgetTest` and `CheckBudgetCommandHandlerTest`: the defaults are stored at the first check and kept when they change, an own budget is kept, cost equal to the budget is used up, the work item is named if both are used up, the event is recorded once per run, and an unknown run is refused
- [x] 2.2 Add `SetBudgetCommand` and `FindBudgetQuery` with their handlers, and verify with unit tests: an amount that is missing, zero or negative is rejected, a budget below the cost is accepted, what is left is never negative, the defaults are shown before the first check, and an unknown work item is reported as such
- [x] 2.3 Add `asf-governance-persistence` with the schema `governance` and its `V1`, `asf-governance-rest-api` with `POST /runs/{id}/budget-checks` and `GET` and `PUT /work-items/{id}/budget`, and `asf-governance-client`; wire them in the control plane with the schema in `PlatformConfiguration` and the two default amounts, refusing to start if one is not above zero; and verify in `FirstSliceTest` over HTTP with the real client: a check before and after the budget is used up, one `BudgetExceeded` in the outbox after two simultaneous checks of the same run, a changed budget in the next check, and 400 and 404 for wrong requests
- [x] 2.4 Describe both endpoints in the README with an example, and the two variables in the configuration table; and verify that the example matches the answer in `FirstSliceTest` and the defaults match `application.yaml`

## 3. The gateway refuses calls without budget

- [x] 3.1 Let `UsageRecorder.record` return the cost and the recorder tell whether usage of a run waits, and add `RunAllowance` to `asf-llm-gateway-core`, which now depends on `asf-governance-api`; and verify with a new `RunAllowanceTest`: each call asks while nothing waits, waiting usage counts without being counted twice, an unreachable control plane allows calls up to what was left, then and for an unknown run without an earlier check the call can be retried, and a raised budget counts at once
- [x] 3.2 Check in `CompleteConversationCommandHandler` before the provider is called, answer 402 in `CompletionController` for a used up budget, and wire the client in `LlmGatewayApplication` with a timeout of 5 seconds; and verify in `CompleteConversationCommandHandlerTest` that a refused call does not reach the provider and records no usage, and with a new test of the controller that the client turns 402 into an exception that is not retried, with the reason, and 503 into one that is
- [x] 3.3 Let `Factory` set the budget defaults, and verify in `DeliveryIT`: with a low budget set right after the intent, the work item is blocked with a reason that names budget and cost, `FakeClaude` gets no further call, a retry without raising blocks again without a call, and after raising it and a retry the work item is done
- [x] 3.4 Adapt the test in `DeliveryIT` that stops the control plane, and verify: calls within the rest of the budget are answered during the outage, then they get 503 without reaching `FakeClaude`, and the usage of that time is reported once afterwards
- [x] 3.5 Verify that `SmokeRehearsalIT` passes and that the defaults leave room for the limit of $2 in `SmokeRun`, so that the smoke test does not end at a budget

## 4. Documentation

- [x] 4.1 Describe in the README how budgets work: what counts, that one call can exceed them, what to do when one is used up, what happens during an outage, and the order of the upgrade and of going back; correct "nothing limits how often you retry" and the sentence on the cost of rework rounds; and verify with `grep -n` that no statement in the README still says that cost has no limit
- [x] 4.2 Correct `docs/requirements/project-structure-and-modules.md`: governance reads the cost from agent execution instead of consuming usage events, `BudgetApi` and the use cases have their real names, the "First slice" lists the new modules, and budget checks are no longer missing; correct the same in `asf-llm-gateway/AGENTS.md`; and verify with `grep -rn -i budget` that no document contradicts the change, apart from the original overview

## 5. Final check

- [x] 5.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass
- [x] 5.2 **(owner)** Confirm the default budgets of $40 per work item and $6 per run, or set others in `application.yaml` and the README, and verify that both name the same amounts
