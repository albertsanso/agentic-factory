# asf-governance-core

The `Budget` aggregate and its use cases.

## Contents

- `Budget`: aggregate root for the budgets of one work item (`BudgetAmounts`: for the work item and for each run) and the runs it announced as exceeded; in package `domain.model`
- `BudgetExceededEvent`: recorded by `Budget`; in package `domain.event`
- `BudgetRepository`: outbound port; it also publishes the events a budget recorded; in package `domain.port`
- `CheckBudgetCommand`, `SetBudgetCommand`, `FindBudgetQuery`: the way in, each with its handler in its own `application.<use case>` package
- `BudgetStatus`, `BudgetView`, `BudgetRejection`: values they answer with

## Rules

- Stores no cost: it asks `RunCosts` of agent execution each time.
- The budget of a work item is stored at its first check, with the defaults of that moment, or earlier when a person sets it. A later change of the defaults does not reach it.
- A used up budget of the work item is named before that of the run.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).

## Dependencies

- Uses: `asf-platform-kernel`, `asf-agent-execution-api`, `asf-work-management-api`, `commons-core`
- Used by: `asf-governance-persistence`, `asf-governance-rest-api`

## Tests

`./mvnw test -pl asf-governance/asf-governance-core -am` (`BudgetTest`, `CheckBudgetCommandHandlerTest`, `BudgetOfAWorkItemTest`).
