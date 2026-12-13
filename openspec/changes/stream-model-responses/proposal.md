# Proposal

## Why

The LLM gateway answers only when the model has finished, so the connection to the worker can be silent for many minutes. A proxy or load balancer between them would cut it, and the answer would be paid for again.

## What Changes

- Keep the connection between gateway and worker active during long answers.
- Stop the model call when the worker is gone.

## Capabilities

### New Capabilities

- `model-call-transport`: long model calls between worker and gateway

### Modified Capabilities

None.

## Impact

- **Affected:** `CompletionController`, `HttpLlmClient`, `LlmApi`. Settles open decision 4 of the structure proposal.
- **Roadmap phase:** 1
- **Depends on:** nothing
