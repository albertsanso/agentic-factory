# Proposal

## Why

The LLM gateway writes token counts to its log and nowhere else. Cost per run, role or work item cannot be reported, and budgets have nothing to count.

## What Changes

- Record the usage of each model call as a `ModelUsageRecorded` event.
- Report usage and cost per run and work item.

## Capabilities

### New Capabilities

- `model-usage-metering`: recording and reporting tokens and cost

### Modified Capabilities

None.

## Impact

- **Affected:** `AnthropicModelProvider`, `CompleteConversationCommandHandler`; new `asf-llm-gateway-persistence`.
- **Roadmap phase:** 1
- **Depends on:** nothing

## Open Questions

- Where do prices come from, and who updates them?
- In which currency are cost and budgets shown? Claude's prices are in dollars; the [mockups](../../../docs/requirements/portal-screens.md) show euros.
