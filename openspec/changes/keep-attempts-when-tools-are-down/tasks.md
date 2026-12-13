# Tasks

## 1. Waiting for the tools

- [x] 1.1 Let `Agent.perform` repeat opening the tools until it succeeds, with a growing delay of at most 30 seconds and a warning for each failure, and verify with unit tests: the run is finished after some failed tries, nothing is reported while the tools are down, and a lost lease ends the wait, both during the delay and while the tools are being opened
- [x] 1.2 Correct the Javadoc of `ToolsUnavailableException`, `Agent.perform` and `AgentLimits`, and verify that it says when the exception costs an attempt and that `retryDelay` also applies to opening the tools
- [x] 1.3 Update the rules in `asf-agent-worker-core/AGENTS.md`, and verify that they separate tools lost during the work, which leave the run for another attempt, from tools that cannot be opened, and name the wait as the exception to the rule that `AgentLimits` bounds every loop

## 2. The whole factory

- [x] 2.1 Add a case to `DeliveryIT` that stops the tool gateway, submits more work items than the worker performs at once (4), and starts it again after at least 15 seconds, five leases, and verify that all of them are `DONE`, with a timeout that allows for the 30-second delay, that the database shows one attempt for each of their runs, and that the case fails without task 1.1
- [x] 2.2 Run `RecoveryIT` with 300 intents and the seed in `docs/verification.md`, and record the result there with date and commit, replacing the statement that this defect is open, and verify that all invariants hold, that the figures match the output, and that the entry compares the work items done and blocked with the 62 and 238 before the change, because the invariants held then too

## 3. Final check

- [x] 3.1 Run `./mvnw verify` and `openspec validate --all --strict`, and verify that both pass
