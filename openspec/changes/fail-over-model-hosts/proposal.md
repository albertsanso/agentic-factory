# Proposal

## Why

The LLM gateway reaches Claude through one endpoint, the Anthropic API. When that endpoint is down or overloaded, every running attempt waits out its retries and then fails, and the work it did in its sandbox is lost. The same Claude models are also served by cloud hosts such as Amazon Bedrock and Google Vertex AI, so an outage of one host need not stop the factory.

Choosing the model and effort per role, which this change first planned, shipped with `add-agent-registry`.

## What Changes

- Serve each call from one of several hosts of the same Claude model: the Anthropic API and cloud hosts. An agent version keeps naming a model, not a host.
- When a host fails a call with an error that a retry might fix, send the same call to the next host, within the same conversation. The worker sees one call.
- Let each repository list the hosts that may receive its traffic, in order. A host that a repository does not allow never receives anything from its runs.
- Record which host answered each call, and price it with that host's price for the model.
- Removed from the earlier scope: a model and effort per agent (done by `add-agent-registry`), and a provider of other vendors' models.

## Capabilities

### New Capabilities

- `model-routing`: choosing the host that serves a model call, and failing over between hosts

### Modified Capabilities

- `model-usage-metering`: usage records the host that answered, and prices depend on host and model

## Impact

- **Affected:** `ModelRoute`, `CompleteConversationCommandHandler`, `RunAllowance` and the budget answer it gets from the control plane, `AnthropicModelProvider` (one instance per host), `PriceList`, `TokenUsage` and the stored usage, `config/model-prices.yaml`, `config/repositories.yaml`, the gateway's credentials and configuration. No new module: the hosts are reached through the same SDK.
- **Roadmap phase:** 1
- **Depends on:** `add-agent-registry` (archived)
