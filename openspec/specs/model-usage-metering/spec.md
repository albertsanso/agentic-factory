# model-usage-metering Specification

## Purpose

Provides the figures behind budgets, cost reports and comparisons between agent versions.

## Requirements

### Requirement: Model calls are metered

The system SHALL record run, role, model, time, uncached input, cache write, cache read and output tokens, and cost for each model call that the provider answered, whether or not the answer was usable.

#### Scenario: Answered call

- **WHEN** a model call completes
- **THEN** its usage is recorded under the model that answered

#### Scenario: Another model takes over

- **WHEN** a model declines a call and a fallback model answers it
- **THEN** the usage of each of the two is recorded under its own model, as one call

#### Scenario: Declined or truncated call

- **WHEN** a call is declined or cut off
- **THEN** the tokens that the provider reports for it are recorded too

#### Scenario: Answer breaks off

- **WHEN** the connection fails after the provider started to answer
- **THEN** the tokens reported until then are recorded

#### Scenario: Rejected call

- **WHEN** the provider rejects a call with an error and no answer starts
- **THEN** nothing is recorded

### Requirement: Cost follows a price list

The system SHALL compute the cost of a call in US dollars from the configured prices of its model at the time of the call, with separate prices for uncached input, cache writes, cache reads and output.

#### Scenario: Price changes

- **WHEN** a price in the list is changed
- **THEN** later calls use the new price, and the cost of earlier calls stays the same

#### Scenario: Configured model without a price

- **WHEN** the gateway starts with a model that has no price
- **THEN** it refuses to start and names the model

#### Scenario: Fallback model without a price

- **WHEN** a model without a price answers a call
- **THEN** the agent gets the answer, the tokens are recorded without a cost, and reports that include the call say that their cost is incomplete

### Requirement: Metering does not interrupt work

The system SHALL pass an answer to the agent without waiting for its usage to be recorded, and SHALL record each call once, however often it is reported.

#### Scenario: Usage cannot be stored

- **WHEN** the control plane is unreachable while an agent works
- **THEN** the agent keeps working within the budget that was left, and the usage is recorded when the control plane is back

#### Scenario: Usage reported twice

- **WHEN** the gateway reports a call again because it got no confirmation
- **THEN** the call is counted once

#### Scenario: Run has ended

- **WHEN** usage arrives for a run that has ended or was cancelled
- **THEN** it is recorded for that run

### Requirement: Cost is visible per work item

The system SHALL report the usage and cost of a work item and of each of its runs, with the number of model calls and the models that answered.

#### Scenario: Two attempts

- **WHEN** a run needed two attempts
- **THEN** the cost of both is included

#### Scenario: Work in progress

- **WHEN** the usage of a work item is requested while a run is going on
- **THEN** the report includes the calls recorded so far

#### Scenario: No model calls yet

- **WHEN** no run of the work item has made a model call
- **THEN** the report shows no calls and no cost

### Requirement: Usage names what was redacted

The system SHALL report, with the usage of a model call, the kind and place of each redaction in the turns that are new since the last answer of the model. The report SHALL NOT contain redacted values.

#### Scenario: Call with a redaction

- **WHEN** the provider answers a call in which a new tool result held a secret
- **THEN** the report of that call names the kind of secret and the tool call

#### Scenario: Call without a redaction

- **WHEN** nothing was redacted from the new turns
- **THEN** the report of the call names no redactions

#### Scenario: Report from an older gateway

- **WHEN** a report says nothing about redactions
- **THEN** the usage is recorded as before, without redactions
