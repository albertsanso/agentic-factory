# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it.

## 1. Runs keep the usage of their model calls

- [x] 1.1 Add the aggregate `ModelCall` with `ModelUsage` and `ModelUsageRecordedEvent`, the port `ModelCallRepository`, and `RecordModelCallCommand` with its handler to `asf-agent-execution-core`, update its `AGENTS.md`, and verify with a new `RecordModelCallCommandHandlerTest`: a call is stored with one event that has the work item, stage and role of the run, an ended or cancelled run is accepted, and an unknown run is refused
- [x] 1.2 Add `UsageLedger`, `ModelCallUsage` and the event `ModelUsageRecorded` to the api, the migration `V4` and the repository in `persistence.modelcall`, the endpoint `PUT /runs/{id}/model-calls/{callId}` with `HttpUsageLedger`, and the registration in `BusConfiguration`; update the `AGENTS.md` of the changed modules; and verify in `FirstSliceTest` over HTTP that a call reported twice leaves one row and one event, also after the run ended, and that an unknown run answers 404, which the client reports as `false`
- [x] 1.3 Add `FindUsageQuery` with its handler and read model, and `GET /work-items/{id}/usage`, update the `AGENTS.md` of the changed modules, and verify in `FirstSliceTest`: the total and the entry per run add up, calls of two attempts of a run are both included, a call with two attempts of models counts once and names both, a missing cost sets `costComplete` to false, a run without calls shows zeros, and an unknown work item gets an empty report
- [x] 1.4 Describe the endpoint in the README with an example, and verify that the example matches the answer in `FirstSliceTest`

## 2. The gateway knows usage and cost

- [x] 2.1 Add `TokenUsage` and the list of usages to `ModelAnswer` and `ModelFailure`, fill them in `AnthropicModelProvider`, update the `AGENTS.md` of both modules, and verify with a new `AnthropicModelProviderTest` against a local HTTP server, which needs the test dependency: a plain answer, cache writes of both durations and cache reads, an entry without a model name, a declined attempt followed by a fallback, a refusal, a truncated answer, a stream that breaks off, and an error without usage
- [x] 2.2 Add `PriceList` to `asf-llm-gateway-core` and verify with a new `PriceListTest`, the first in this module: each of the five prices is applied without rounding, and a model without a price has no cost
- [x] 2.3 Add `config/model-prices.yaml` with the prices of the design after checking them against the pricing page again, read it in `LlmGatewayApplication` from `ASF_MODEL_PRICES_FILE`, refuse to start without a price for `ASF_LLM_MODEL`, update the `AGENTS.md` and the configuration table in the README, and verify with a test of the wiring that a known model starts and an unknown one fails with a message that names the model and the file

## 3. The gateway reports each call

- [x] 3.1 Add `UsageRecorder` with its queue to `asf-llm-gateway-core`, which now depends on `asf-agent-execution-api`, update the `AGENTS.md`, and verify with a new `UsageRecorderTest`: a failing ledger does not hold up the caller, deliveries are repeated with the same ID until one succeeds, an unknown run is dropped and the next call still delivered, and closing empties the queue or gives up after its limit
- [x] 3.2 Let `CompleteConversationCommandHandler` record answers and failures that carry usage, move the log line from `AnthropicModelProvider` to `UsageRecorder`, and verify with a new `CompleteConversationCommandHandlerTest`: an answer and a broken answer are recorded once, the failure still reaches the caller, and a failure without usage records nothing
- [x] 3.3 Wire `HttpUsageLedger` in `LlmGatewayApplication` with `ASF_CONTROL_PLANE_URL` and timeouts, close the recorder on shutdown, set the variables in `Factory`, update the `AGENTS.md`, and verify in `DeliveryIT` that the usage of a delivered intent has as many calls as `FakeClaude` answered, with their tokens and cost, split over the runs of the Coder and the Tester
- [x] 3.4 Verify in `DeliveryIT` that the gateway keeps answering while the control plane is stopped, and that the usage of that time is reported once after it is back
- [x] 3.5 Compare the calls and tokens of the usage report with `MeteredClaude` in `SmokeRun`, where cache writes and reads are counted too, without comparing the cost, because `MeteredClaude` uses the highest prices; and verify that `SmokeRehearsalIT` passes

## 4. Documentation

- [x] 4.1 Describe in the README what the cost includes, why it can differ from the bill, who updates the prices and when, and the order of the upgrade; and verify that the variables and defaults match `application.yaml`
- [x] 4.2 Correct `docs/requirements/project-structure-and-modules.md`: `ModelUsageRecorded` belongs to `asf-agent-execution-api`, `asf-llm-gateway-core` uses agent-execution, governance consumes the event from there, the planned `asf-llm-gateway-persistence` keeps only the cache, and "The LLM gateway only forwards" no longer names usage events as missing; correct the same in `asf-llm-gateway/AGENTS.md`; and verify with `grep` that no document still places the event or the stored usage in the LLM gateway, apart from the original overview

## 5. Final check

- [x] 5.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass
- [ ] 5.2 **(owner)** Run the smoke test with the real Claude API, which costs money, and verify that the usage report matches the calls and tokens in `smoke-report.json`; add the result to `docs/verification.md`
