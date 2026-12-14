# Proposal

## Why

The LLM gateway writes token counts to its log and nowhere else. Cost per run, role or work item cannot be reported, and budgets have nothing to count.

## What Changes

- Record the usage and cost of each model call with its run, and publish it as a `ModelUsageRecorded` event. This includes attempts that Claude declined before another model took over, and answers that broke off.
- Compute the cost in US dollars, from a price list in the repository that the project owner keeps up to date.
- Report usage and cost of a work item and of each of its runs over HTTP.

Not included:

- Stopping work that costs too much. That is `add-run-budgets`.
- Usage per attempt, and time taken per call. That is `trace-agent-runs` and `add-observability`.
- Figures over a period or per role for all work items. That is `add-factory-dashboard`; role and time are stored, so it can compute them.
- Other currencies. The [mockups](../../../../docs/requirements/portal-screens.md) show euros; converting needs an exchange rate and is left to the portal.

## Capabilities

### New Capabilities

- `model-usage-metering`: recording and reporting tokens and cost

### Modified Capabilities

None.

## Impact

- **Affected:** `AnthropicModelProvider`, `CompleteConversationCommandHandler`, `ModelAnswer`, `ModelFailure` and the wiring of the LLM gateway; `asf-agent-execution` (a new interface, endpoint, aggregate and tables); `BusConfiguration`; new file `config/model-prices.yaml`; README.
- **New connection:** the LLM gateway calls the control plane. It needs `ASF_CONTROL_PLANE_URL` if that does not run on the default port.
- **No new module:** usage is stored by `asf-agent-execution`, not by the planned `asf-llm-gateway-persistence`. The design says why.
- **Roadmap phase:** 1
- **Depends on:** nothing
