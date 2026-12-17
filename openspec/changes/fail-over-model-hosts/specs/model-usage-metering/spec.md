# Spec Delta

## MODIFIED Requirements

### Requirement: Model calls are metered

The system SHALL record run, role, model, host, time, uncached input, cache write, cache read and output tokens, and cost for each model call that a host answered, whether or not the answer was usable.

#### Scenario: Answered call

- **WHEN** a model call completes
- **THEN** its usage is recorded under the model and the host that answered

#### Scenario: Another model takes over

- **WHEN** a model declines a call and a fallback model answers it
- **THEN** the usage of each of the two is recorded under its own model, as one call

#### Scenario: Another host takes over

- **WHEN** a host breaks off an answer and another host then answers the call
- **THEN** the tokens that each host reported are recorded under that host, as one call

#### Scenario: Declined or truncated call

- **WHEN** a call is declined or cut off
- **THEN** the tokens that the host reports for it are recorded too

#### Scenario: Answer breaks off

- **WHEN** the connection fails after the host started to answer
- **THEN** the tokens reported until then are recorded

#### Scenario: Rejected call

- **WHEN** a host rejects a call with an error and no answer starts
- **THEN** nothing is recorded for that host

### Requirement: Cost follows a price list

The system SHALL compute the cost of a call in US dollars from the configured prices of its model on the host that answered, at the time of the call, with separate prices for uncached input, cache writes, cache reads and output. A model without a price of its own on a host SHALL take the model's general price.

#### Scenario: Price changes

- **WHEN** a price in the list is changed
- **THEN** later calls use the new price, and the cost of earlier calls stays the same

#### Scenario: Host charges more

- **WHEN** a host has its own price for a model and answers a call
- **THEN** the call costs that host's price

#### Scenario: Configured model without a price

- **WHEN** the gateway starts with a model that has no price
- **THEN** it refuses to start and names the model

#### Scenario: Fallback model without a price

- **WHEN** a model without a price answers a call
- **THEN** the agent gets the answer, the tokens are recorded without a cost, and reports that include the call say that their cost is incomplete
