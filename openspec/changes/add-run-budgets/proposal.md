# Proposal

## Why

The only limit on cost is 100 model calls per run. There is no limit in money, none per work item, and no way to see what is left. With rework rounds, one intent can take 8 runs before a person is asked, and nothing limits how often a person retries.

## What Changes

- Give every work item a budget in US dollars, and every run of it another. The defaults are $40 and $6, the figures of the [mockups](../../../docs/requirements/portal-screens.md), and can be configured.
- Check what is left before each model call, and refuse the call if nothing is.
- Block the work item when a call is refused. The blocked reason says which budget is used up, how large it is and what was spent. `BudgetExceeded` is recorded.
- Show the budget of a work item and what is left of it over HTTP, and let a person change it, also while agents work.
- While the control plane is unreachable, agents keep working only within what was left when the gateway last asked.

Not included:

- Messages to the owner. That is `add-chat-notifications`; until then the blocked reason is what tells them.
- Default budgets per role or per project. They come with `add-agent-registry` and `set-up-projects`.
- Limits on tokens or time, and limits for all work items together.
- Keeping the unfinished work of a run that is stopped. As for any failed run, its sandbox is lost and a retry starts the stage over.

## Capabilities

### New Capabilities

- `run-budgets`: cost limits per run and work item

### Modified Capabilities

- `model-usage-metering`: an outage of the control plane no longer lets agents work without limit, only within the budget that was left

## Impact

- **Affected:** `CompleteConversationCommandHandler`, `UsageRecorder`, `CompletionController` and the wiring of the LLM gateway; `asf-agent-execution` (a new interface and query for cost); `BusConfiguration`, `ContextConfiguration` and `PlatformConfiguration`; README.
- **New modules:** `asf-governance` with `api`, `core`, `persistence`, `rest-api` and `client`, and the database schema `governance`.
- **Not affected:** the agent worker and the workflow. A refused call fails the run, and a failed run already blocks the work item.
- **Upgrade:** the control plane must be upgraded before the LLM gateway.
- **Roadmap phase:** 1
- **Depends on:** `meter-model-usage` (done)
