# Tasks

## 1. Stopping a call to Claude

- [x] 1.1 Have `AnthropicModelProvider` turn the raw `InterruptedException` of the SDK into a retryable `ModelFailure` with the interrupt flag set, and make no call on a thread that is already interrupted; verify with `AnthropicModelProviderTest` against a local server that an interrupt before the answer starts closes the connection, is not retried and carries no usage
- [x] 1.2 Verify with `AnthropicModelProviderTest` that an interrupt during the answer closes the connection, is not retried and carries the usage reported until then
- [x] 1.3 Verify with `CompleteConversationCommandHandlerTest` that the usage of an interrupted call is recorded and taken off the budget, also with the interrupt flag set
- [x] 1.4 Update the `AGENTS.md` of `asf-llm-gateway-adapter-anthropic`; verify that it says that an interrupt ends a call and what is then recorded

## 2. Heartbeats from the gateway

- [x] 2.1 Have `CompletionController` answer callers that accept `text/event-stream` with heartbeats and a final `completion` or `problem` event once the first interval has passed, and as before until then; verify with `CompletionControllerTest` a slow answer, a slow 402, 503 and 502, an unexpected exception, and that quick calls keep their status and JSON
- [x] 2.2 Verify with `CompletionControllerTest` that a caller without `text/event-stream` gets a slow answer and a slow failure with status and JSON as before
- [x] 2.3 Interrupt the call when a heartbeat cannot be written, only while it is running, and clear the flag before the request ends; verify with a test that a closed connection interrupts the provider within two intervals, and with a test that repeats calls which end at the moment of a heartbeat that every stream is well formed
- [x] 2.4 Add `asf.llm.heartbeat-interval` (`ASF_LLM_HEARTBEAT_INTERVAL`, 10s), refusing zero or less and more than 15 seconds; verify with a test in `asf-llm-gateway-runtime` that such a setting stops the start with a message that names it
- [x] 2.5 Verify with `TracesTest` of `asf-llm-gateway-runtime` that the span of a slow call to Claude still belongs to the trace of the request
- [x] 2.6 Update the `AGENTS.md` of `asf-llm-gateway`, its `-rest-api` and its `-runtime`, and the table of settings in the README; verify that they name the form of the stream, the setting and that a failure can come as an event

## 3. Reading them in the worker

- [x] 3.1 Have `HttpLlmClient` ask for an event stream and read both forms by content type, with a `problem` event treated like the status it holds and a stream without a final event as a failure to try again; verify with `CompletionControllerTest` for the pair, and with a test of the client against a local server for a stream that breaks off
- [x] 3.2 Add the idle limit `asf.worker.model-idle-timeout` (45s), which applies once the stream has started, and raise `asf.worker.model-timeout` to 60 minutes; verify with a test of the client that silence after a heartbeat fails as one to try again, that heartbeats keep a longer call alive, and that a gateway which sends nothing at first is waited for
- [x] 3.3 Verify with a test of the client that interrupting a call closes its connection, before the stream started and after it
- [x] 3.4 Update the `AGENTS.md` of `asf-llm-gateway-client` and `asf-agent-worker-runtime`; verify that they name both limits and what the idle limit does not cover

## 4. Documentation

- [x] 4.1 Say in the README what a proxy between worker and gateway must do (idle timeout above 15 seconds, no buffering), that stopped calls are recorded with less output than they had, and how to upgrade; verify that it agrees with the design
- [x] 4.2 Mark open decision 4 in `docs/requirements/project-structure-and-modules.md` as settled; verify that it names the decision and this change

## 5. Checks with all processes

- [x] 5.1 Let `Factory` put a proxy with an idle timeout of 2 seconds between worker and gateway, with an interval of 500 ms, and verify in `DeliveryIT` that an intent whose answers take 5 seconds is delivered with one call to Claude per step
- [x] 5.2 Let `FakeClaude` hold an answer open and notice that its caller is gone; verify in `DeliveryIT` that cancelling a work item, and in `RecoveryIT` that killing the worker, ends the call within 30 seconds
- [x] 5.3 Verify that `./mvnw clean verify` and `./mvnw clean verify -Precovery` pass
