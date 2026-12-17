# Design

## Context

The LLM gateway has one `ModelProvider`, `AnthropicModelProvider`, built on one `AnthropicClient` for the Anthropic API. For each call, `CompleteConversationCommandHandler` asks `RunAllowance` for the run's budget. That answer from the control plane also carries the model and effort of the run's agent version. The handler then builds a `ModelRoute` and calls the provider. The gateway keeps no state between calls: the worker sends the whole conversation every time.

The worker retries a call that fails with a retryable `LlmException` (`Agent.complete`, `AgentLimits.retries`, delays that double). When the retries are used up, the attempt fails, and the next attempt starts with a fresh sandbox.

`AnthropicModelProvider.params()` relies on several API features at once:

- top-level `cacheControl`
- `outputConfig.effort` and a JSON output format
- `eagerInputStreaming` on tools
- server-side fallback (beta `SERVER_SIDE_FALLBACK_2026_07_01`)

## Goals / Non-Goals

**Goals:**

- One call of an attempt survives an outage of one host, without the worker noticing.
- The gateway stays stateless towards runs: the run's allowed hosts come with each call's allowance.

**Non-Goals:**

- Models of other vendors. Agents name Claude models only.
- Choosing the host for cost or speed. The order is the repository's, and failover is the only reason to move.
- Load balancing between hosts.

## Decisions

### Spike before implementation

Three questions decide whether this design holds. They are answered first, against SDK 3.21.0 and each host:

1. **Replay across hosts.** Does a conversation that one host answered, including thinking blocks with their signatures and tool-use IDs, replay on another host? If not, failover can only happen before the first answer of an attempt, and the spec's "Conversation continues on another host" scenario falls.
2. **Features per host.** Which hosts support each of the features listed in the Context?
3. **SDK backends.** Does the SDK reach Bedrock and Vertex through the same `AnthropicClient` interface, and how does it authenticate?

### One adapter, one client per host

Each host gets its own `AnthropicModelProvider` instance over an `AnthropicClient` built for that host's backend. A host is a named entry in the gateway's configuration, with:

- its backend and credentials
- the name it uses for each model
- the API features it supports

When a host lacks a feature, `params()` leaves that feature out.

- *Alternative: one adapter module per host.* Rejected: the request and answer formats are the same, so the modules would be copies of one another.

### Failover inside the gateway, per call

A new `ModelProvider`, `FailoverModelProvider`, sits in `-core` between the handler and the host providers. It tries the run's allowed hosts in order. It moves to the next host on a `ModelFailure` that is retryable, and on a host that does not serve the model. It stops on any other failure. When the last host fails, it throws a retryable `ModelFailure`, so the worker's retries remain the outer loop. Each host's partial usage is recorded before the next host is tried.

- *Alternative: per attempt, chosen by the control plane.* Rejected: an outage would still cost the attempt's sandbox work, which is what this change sets out to avoid.
- *Alternative: let the worker choose the host.* Rejected: the worker has no say over where data goes, and must not learn about hosts.

### The policy travels with the allowance

`config/repositories.yaml` gets an optional ordered list of host names per repository. The control plane checks the names against the hosts the gateway is configured with and refuses to start on an unknown one. The answer behind `RunAllowance.require` carries the run's model, effort and host order. An empty list means the Anthropic API only. `ModelRoute` gains the ordered hosts.

- *Alternative: the gateway reads `repositories.yaml`.* Rejected: only the control plane knows which repository a run belongs to. The gateway would need its own copy of the file, and the two copies could drift.

### Model names and prices per host

The agent version keeps the Anthropic model name. That name is also the key in `model-prices.yaml` and in usage records. Each host maps it to its own name when it sends the call.

In `model-prices.yaml`, a model keeps its general price and may get a price per host. `TokenUsage` and the stored usage gain the host.

## Risks / Trade-offs

- **[Prompt cache lost on a switch]** The first call on a new host is billed as uncached input → acceptable during an outage. The cost is visible because usage records the host.
- **[Calls wait longer during an outage]** Every call tries the first host before the next one → accepted, see "No memory of failed hosts".
- **[Hosts diverge in features]** A host without the JSON output format or effort behaves differently from the agent's tested setup → the spike decides whether a host qualifies. A host that lacks a feature the agent needs is not offered for failover.
- **[Credentials for cloud accounts]** The gateway now holds AWS or GCP credentials → they stay in the gateway, the only process with model credentials, and are read like the Anthropic key.
- **[Budget checked once per call]** A call that fails over spends on two hosts after one budget check → as today with a broken-off answer. The overshoot is limited to one call.

### A rate limit does not fail over

A 429 goes back to the worker as before, since it may be our own quota rather than an outage.

### No memory of failed hosts

Every call tries the hosts in order, so calls wait longer during an outage. This keeps the gateway without state about hosts.

### Both processes read the host names

`config/model-hosts.yaml` lists the hosts, without credentials. The gateway builds its clients from it and the control plane checks the host lists of the repositories against it, as both read `config/model-prices.yaml`. Credentials stay in the gateway's environment.

## Spike results

### SDK backends (task 1.1, checked on 2026-12-17)

Read in the source of anthropic-sdk-java at tag `v3.21.0`; `Backend` in the local `anthropic-java-core` 3.21.0 sources.

| Host | Artifact and class | Authentication (`fromEnv()`) | What the backend changes |
| --- | --- | --- | --- |
| Bedrock, `bedrock-mantle` | `anthropic-java-bedrock`, `BedrockMantleBackend` | `AWS_BEARER_TOKEN_BEDROCK` or `ANTHROPIC_AWS_API_KEY`, else the AWS credential chain (SigV4); region from the AWS region chain | Messages API with SSE; `model` stays in the body |
| Bedrock, `bedrock-runtime` | `anthropic-java-bedrock`, `BedrockBackend` | `AWS_BEARER_TOKEN_BEDROCK`, else the AWS credential chain | Moves `model` to the path, removes `stream`, moves beta and version headers into the body, turns the AWS event stream into SSE |
| Vertex AI | `anthropic-java-vertex`, `VertexBackend` | Application Default Credentials; `CLOUD_ML_REGION` and `ANTHROPIC_VERTEX_PROJECT_ID` | Moves `model` to the path, moves the version header into the body; leaves beta headers |

All three implement `Backend`, so each works with `AnthropicClient` through `AnthropicOkHttpClient.builder().backend(...)`, and the one-adapter decision holds. The two artifacts are not yet dependencies of the project.

Model names, from the Claude platform docs: Bedrock uses `anthropic.claude-opus-5-5`, on `bedrock-runtime` with an inference-profile prefix such as `global.`; Vertex AI uses `claude-opus-5-5`.

From the same docs, to be confirmed by task 1.3:

- No cloud endpoint supports server-side fallback. A call that a model declines on a cloud host is not retried on another model.
- `bedrock-runtime` does not support top-level `cache_control`, which the gateway relies on. Proposed: use `bedrock-mantle` for Bedrock. The docs say that some models there need access to be granted.
- The docs do not say whether the cloud endpoints support eager input streaming, or effort as the gateway sends it.

## Migration Plan

1. The usage store gets a host column. Existing rows are the Anthropic API's.
2. Without host lists in `repositories.yaml` and without cloud hosts configured, behaviour is unchanged.
3. Rollback: remove the host lists; the gateway uses the Anthropic API only.
