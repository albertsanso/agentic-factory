# Proposal

## Why

All roles share one model and effort, set by environment variables, and Claude is the only provider. Simple work costs as much as hard work, and an outage of the provider stops the factory.

## What Changes

- Choose the model and effort from the agent definition.
- Add a second provider behind the same contract.
- Fail over according to a configured order.

## Capabilities

### New Capabilities

- `model-routing`: choosing the model and provider for a request

### Modified Capabilities

None.

## Impact

- **Affected:** `ModelRoute`, `CompleteConversationCommandHandler`, `CompletionRequest`, `ModelRequest`; phase 3: `asf-llm-gateway-adapter-openai`.
- **Roadmap phase:** 1
- **Depends on:** `add-agent-registry`

## Open Questions

- The proposal places the second provider in phase 3. Should this change be split then?
