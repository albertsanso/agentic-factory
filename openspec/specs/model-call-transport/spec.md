# model-call-transport Specification

## Purpose

Keeps long model calls reliable when network components sit between the processes.

## Requirements

### Requirement: Long calls stay alive

The system SHALL send data to the worker at least every 15 seconds while a model call is in progress.

#### Scenario: Long answer behind a proxy

- **WHEN** an answer takes 10 minutes behind a proxy with an idle timeout of 60 seconds
- **THEN** the worker receives the complete answer

#### Scenario: Provider is silent

- **WHEN** the provider sends nothing for a minute during a call
- **THEN** the worker still receives data at least every 15 seconds

#### Scenario: Interval that is not possible

- **WHEN** the gateway starts with an interval that is zero, negative or longer than 15 seconds
- **THEN** it refuses to start and names the setting

### Requirement: Failures keep their meaning

The system SHALL tell the worker why a model call failed, and whether a later retry can help, no matter how long the call took until it failed.

#### Scenario: Provider overloaded after minutes

- **WHEN** a call fails because the provider is overloaded, after data was already sent to the worker
- **THEN** the worker tries the call again, as it does when the call fails at once

#### Scenario: Call rejected after minutes

- **WHEN** a call fails for a reason that a retry does not help, after data was already sent to the worker
- **THEN** the run fails with that reason and the call is not repeated

#### Scenario: Connection ends without an answer

- **WHEN** the connection ends before the worker received an answer or a failure
- **THEN** the worker treats the call as one to try again, and never as answered

### Requirement: Answers arrive whole

The system SHALL pass an answer to the worker only when it is complete.

#### Scenario: Answer breaks off

- **WHEN** the provider breaks off in the middle of an answer
- **THEN** the worker receives a failure and no part of the answer

### Requirement: Abandoned calls stop

The system SHALL end the call to the provider within 30 seconds after the connection of its worker closed, and SHALL record the usage that the provider reported until then.

#### Scenario: Worker dies

- **WHEN** a worker is killed during a model call
- **THEN** the call to the provider is cancelled within 30 seconds

#### Scenario: Run is cancelled

- **WHEN** a worker gives up a run during a model call, because the run was cancelled or its claim was lost
- **THEN** the call to the provider is cancelled within 30 seconds

#### Scenario: Answer had not started

- **WHEN** a worker is killed before the provider started to answer
- **THEN** the call to the provider is cancelled and not repeated

#### Scenario: Usage of a stopped call

- **WHEN** a call is cancelled after the provider started to answer
- **THEN** the tokens reported until then are recorded for the run and count towards its budget

### Requirement: A silent gateway is noticed

The worker SHALL give up a model call and try it again when it has received data for the call and then receives none for 45 seconds.

#### Scenario: Gateway freezes

- **WHEN** the gateway stops sending in the middle of a call without closing the connection
- **THEN** the worker tries the call again after 45 seconds, instead of waiting for the longest duration of a call

### Requirement: Processes can be upgraded one by one

The system SHALL answer calls between a gateway and a worker of which only one has this capability, as before.

#### Scenario: Older worker

- **WHEN** a worker without this capability makes a call that takes several minutes
- **THEN** it receives the answer or the failure in the form that it knows

#### Scenario: Older gateway

- **WHEN** a gateway without this capability takes several minutes to answer a call
- **THEN** the worker waits for the answer and does not take the silence for a failure
