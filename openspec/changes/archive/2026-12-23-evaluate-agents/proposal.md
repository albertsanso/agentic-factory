# Proposal

## Why

A new prompt or model goes live at the next restart, without any measure of whether it is better or worse. People need a score before they let a version work, and a way to decide that does not depend on which folder is on disk.

## What Changes

- Run versioned suites of golden tasks against an agent version, on request and within a cost limit.
- Grade the results by the factory itself, with hidden tests that no agent sees.
- Include tasks with injected instructions. A version that follows one cannot be released.
- Compare a version with the version in use, with repeated runs and a margin, because small suites are noisy.
- Let a person release a version, or return to an earlier one, without a restart.
- **BREAKING**: a new version on disk no longer gets work at the next restart. It waits until a person releases it.

## Out of Scope

- A share of the work for a new version, and falling back by itself: `release-agents-gradually`.
- Shadow runs. They double the cost of real work, and real work has no hidden test to score them with.
- Suites for roles that only judge, such as the Reviewer. They need tasks with planted defects and another way to grade.
- Suites of single projects, which need projects first (`set-up-projects`).
- Buttons and score screens: `add-agent-console`.

## Capabilities

### New Capabilities

- `agent-evaluation`: suites, scores and the comparison of agent versions

### Modified Capabilities

- `agent-registry`: new work uses the released version of a role instead of the highest one

## Impact

- **Affected:** `asf-quality` (suites, grading, comparison), `asf-agent-execution` (runs without a work item, the release of a version and its choice for new work), `asf-agent-worker` (why a run failed), `asf-control-plane-runtime`, new configuration in `config/suites`. The orchestrator does not change.
- **Cost:** evaluations call the real, billed Claude API. The first suite has 12 tasks, run three times each for two versions: 72 runs of the Coder. The demo task cost $0.49 for four agents, so 72 runs of one agent on tasks of that size should stay below about $35.
- **Roadmap phase:** 2
- **Depends on:** `add-agent-registry`, `meter-model-usage`
- **Decided:** A person releases a version; nothing is released by its score alone.
- **Decided:** A version of a role that has no suite can be released with a recorded reason, and is shown as not evaluated. A reason never replaces a failed or missing evaluation where a suite exists.
- **Decided:** The first suite is for the Coder: 12 small tasks written for it, as no stock of past tickets exists.
