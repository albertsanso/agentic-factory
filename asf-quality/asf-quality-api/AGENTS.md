# asf-quality-api

Contract of verifications and evaluations.

## Contents

- `VerificationApi` (request, withdraw) with `Criteria`, for the orchestrator
- `VerificationRecords`: the findings of the latest verification of each stage (`VerificationRecord`, `FindingRecord`, `CriterionRecord`), for governance and change delivery
- `CoverageSupport`: whether the coverage of a repository can be measured, for work management
- `EndToEndSupport`: whether end-to-end tests of a repository can be run, for project workflow
- `RepositorySearch` (with `SearchCriterion`, `SearchResult`): searches one repository for an advisory, a dependency or a text, for work management; minutes long, so called outside a transaction
- `AgentEvaluations`: how a version stands against the released one, its score (`Score`: graded trials passed in the latest complete evaluation), and why it cannot be evaluated, for agent execution
- `StageVerified` (with `Verdict`), `FindingAccepted`, `EvaluationRequested`, `EvaluationEnded`: published events

## Rules

- Depends only on `asf-platform-kernel`. The events are stored in the outbox by class name: do not rename them.

## Tests

No tests of its own.
