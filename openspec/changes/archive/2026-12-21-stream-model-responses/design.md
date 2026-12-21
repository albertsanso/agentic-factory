# Design

## Context

See [proposal.md](proposal.md) for the motivation.

- The gateway already streams from Claude. `AnthropicModelProvider` collects the events, and `CompletionController` sends the finished answer as one JSON document. Only the connection to the worker is silent.
- Failures are HTTP statuses: 402 for a used up budget, 503 for one to try again, 502 for any other. `HttpLlmClient` reads only 503 as worth a retry.
- The SDK drops the `ping` events of Claude, so nothing in the gateway sees them.
- A server notices that a client is gone only when it writes. The gateway writes nothing until the end, so it completes and pays for abandoned calls.
- `asf.worker.model-timeout` (30 minutes) covers the whole call with its body, not the time between two pieces of data.
- The worker interrupts its call when the run is cancelled or its claim is lost.

Checked with a throwaway program against the SDK in use (3.21.0), with a call on a virtual thread:

| Interrupt of | Connection | What the caller sees |
| --- | --- | --- |
| Call to Claude, before the answer starts | closed at once, no retry | a raw `InterruptedException` that no signature declares; the interrupt flag is cleared |
| Call to Claude, during the answer | closed at once, no retry | `AnthropicIoException`; the interrupt flag is set |
| Call of the worker, before and during the answer | closed at once | `IOException` |

## Goals / Non-Goals

**Goals:**

- The contract `LlmApi` and the domain do not change: this is a matter of transport.
- The way of calls that are answered or fail quickly stays as it is.

**Non-Goals:**

- Showing answers while they are written. Putting back redacted values, dropping what precedes a fallback, and recognising summaries all need the whole message, and no planned change needs parts.
- Resuming a call. If the gateway stops or the connection breaks, the answer is lost and the worker calls again, as today.

## Decisions

### Heartbeats in an event stream, then one final event

A call that is not over after the first interval is answered with status 200 and `text/event-stream`. Each heartbeat is a comment line (`: heartbeat`). The end is one event: `completion` with the JSON of `Completion`, or `problem` with a `ProblemDetail` that holds the status which the call would have had. A stream without a final event is a failure to try again.

A call that is over before the first heartbeat is answered as today, with its own status and JSON. `HttpLlmClient` decides by the content type. It needs the way without a stream in any case, for 401 and 403 and for an older gateway.

The response carries `Cache-Control: no-store` and `X-Accel-Buffering: no`, so that proxies pass the heartbeats on.

*Alternatives:*

- White space before the JSON document. Older workers could read the answer, but after the first heartbeat a failure would reach them as status 200, and they would take it for an answer without content.
- Asking for the result (202 and polling). It would survive a broken connection, but the gateway would have to keep answers, and it holds no state.
- Relying on TCP keep-alive. Proxies measure the silence of the content and not of the connection.

### Only for workers that ask for it

`HttpLlmClient` sends `Accept: text/event-stream, application/json`. Without `text/event-stream` the gateway answers as today, without heartbeats. Abandoned calls of such workers are not noticed.

### The call stays on the thread of the request

A second virtual thread sends the heartbeats. The call keeps its thread and with it the parent of its spans. A lock covers every write and the state of the call (running, over), so that a heartbeat never lands in the final event and none is sent after it.

If a heartbeat cannot be written, the second thread interrupts the first, under the same lock and only while the call is running. The interrupt needs no change of the port `ModelProvider`. The request thread clears the flag before it ends, because Tomcat may use it again.

*Alternatives:*

- `SseEmitter` or `StreamingResponseBody`. They move the work to another thread, which loses the span, and send the status before the call has failed or not.
- A cancellation token through command and port. It says more openly what happens, but every layer would have to know it, and the SDK reacts to an interrupt anyway.

### An interrupted call is a `ModelFailure`

`AnthropicModelProvider.send` turns the raw `InterruptedException` into a `ModelFailure` to try again, and sets the flag again. It makes no call if the thread is already interrupted, which covers a worker that leaves during the budget check. `CompleteConversationCommandHandler` then records what the call used, as for any answer that broke off.

### Interval of 10 seconds

`asf.llm.heartbeat-interval` (`ASF_LLM_HEARTBEAT_INTERVAL`), 10 seconds. The first write after the end of a worker can still succeed, so it takes up to two intervals to notice: 20 seconds, within the 30 of the spec. Zero or less, or more than 15 seconds, stops the start.

### Two limits in the worker

- `asf.worker.model-idle-timeout`, 45 seconds: the longest silence once the event stream has started. `HttpLlmClient` closes the stream when it passes, which becomes a `LlmException` to try again. It allows four missed heartbeats.
- `asf.worker.model-timeout` stays the limit of the whole call and rises from 30 to 60 minutes, as a dead gateway is now noticed earlier.

The idle limit does not apply before the stream has started. A gateway that is silent then may be an older one, and giving up its calls would pay for each of them several times.

## Risks / Trade-offs

- [Usage of stopped calls is recorded too low: Claude reports the number of output tokens only at the end, and nothing before the answer starts, while today an abandoned call runs to its end and is recorded exactly] → Accepted. `model-usage-metering` asks for the tokens reported until then. An estimate would mix guesses with reported figures. Whether and how the provider bills a stopped call is not documented where we looked.
- [A worker whose machine or network vanishes closes no connection; writes succeed until TCP gives up, which can take many minutes] → The call then usually runs to its end, as today. The spec speaks of closed connections.
- [A gateway that freezes before the first heartbeat is noticed only by the limit of the whole call] → This takes a freeze within the first 10 seconds of a call. If the process dies instead, the connection breaks at once.
- [A proxy that collects the whole answer before it passes it on defeats the heartbeats] → The header above turns this off in nginx; the README says what a proxy must do.
- [Interrupts depend on how the SDK handles them] → Tests of `AnthropicModelProvider` check both cases of the table against a local server, so an update of the SDK that changes it fails the build.

## Migration Plan

Either process can be replaced first, but the gain comes only when both are new. The gateway first is the order of the README for other changes. Going back needs nothing. Database, workflow steps and `dbos.application.version` do not change.
