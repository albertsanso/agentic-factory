# asf-quality-core

The verification of the exit criteria of a stage, the accepted findings, and the evaluations of agent versions.

## Contents

- Package `domain.model`: `Verification` (aggregate: pending, running with a lease, passed, failed, broken, withdrawn; at most 3 attempts), `AcceptedFinding` (aggregate), `Criteria`, `Criterion`, `Finding`, `Acceptance`, `CheckContext`, `CheckResult`, `CoverageRule`, `EndToEndRule`
- Package `domain.event`: `StageVerifiedEvent`, `FindingAcceptedEvent`
- Package `domain.port`: `FactoryCheck` (one check that the factory runs itself), `VerificationRepository`, `AcceptedFindingRepository`, `SecurityApprovers`, `CoverageRules`, `EndToEndRules`
- `SandboxCleanup`: removes the sandboxes of checks; a removal that fails is noted (`SandboxRemovals`) and tried again by `VerificationSweep` through `RemoveCheckSandboxesCommand`. `CheckSandboxes` derives the IDs of the sandboxes of an attempt, so that claiming a lost attempt, ending it as broken or withdrawing a running one notes them all for removal
- `ScanCheck` (secrets, code, dependencies): runs `asf-scan` in a sandbox of purpose `SCAN`, reads its document strictly (`ScanDocument`) and applies the policy: only added lines, severities, registries, licences and the age of the data
- `RepositoryFind` (`SearchRepositoryQuery`): runs `asf-scan find` in a sandbox of purpose `SCAN` at the head of a repository and reads the document strictly; whatever keeps it from being complete is `UNKNOWN`, also build files that cannot be read for a criterion about dependencies
- `TestsCheck` (weakened tests, from the patch and `QualityRules`) and `CoverageCheck` (measures in a fresh sandbox, reads JaCoCo or LCOV with `CoverageReports`, keeps the total of each base commit through `CoverageBaselines`; a report that counts no line at all is broken, never 0 of 0; for `coverage-gain` it measures the base first, and a build that only fails with the change is an unmet criterion)
- `TestOnlyCheck` (`test-only`): every changed file must be test code (`QualityRules.isTestCode`; links and submodules never are). A file left as the last imported change had it is what a person committed and does not count
- `EndToEndCheck` (`end-to-end`): in one `PREVIEW` sandbox it builds, starts the application and runs the tests against `localhost`; after a failure the same steps run once on the base commit, and failing there too is a broken check
- `Verifier`: evaluates the findings of the agent's report and of the checks against the criteria; `CheckReports`: the JSON of `check-report` and the findings of agent reports
- Use cases in `application.<use case>`: request, claim, renew, evaluate, withdraw, find, find latest, accept a finding, find coverage support, find end-to-end support

## Evaluations

- Package `domain.model`: `Evaluation` (aggregate: one version of a role on the current suite versions, running, complete or incomplete, with its `Trial`s), `Suite`, `SuiteTask`, `SuiteRef`
- `SuiteCatalogue` (from `DeclaredSuite`s; `InvalidSuiteException` names the file): validates the suites; the highest version of each counts
- `TrialGrader`: a fresh sandbox at the commit with the collected change, the hidden files written over it, then the test without a shell
- `Comparison` (pure), `EvaluationResults`, `EvaluationReports`: the verdict and the report are computed from stored trials
- Outbound ports: `EvaluationRepository`, `SuiteVersions`, `TrialStages`
- Use cases: publish suite versions, request, stop, record the end of a trial, start trials, claim and renew a grading, grade, end evaluations, find one, find many, find the standing of a version, its score (`FindScoreQuery`) and why it cannot be evaluated (`EvaluationRule`, which the request asks too)

## Rules

- Whatever keeps the factory from running or grading a trial never fails it: it gets a new run, at most 3 tries (`Trial.MAX_TRIES`). Every try has a new ID, which is its run and takes the place of a work item, so that it starts from the commit alone.
- The end of a run and a grade name the run they are for, so that what comes late or twice changes nothing.
- A trial ends with `TrialEnded`; nothing here waits inside a workflow.

- A check that could not run is never passed: a criterion whose check is missing or unreadable is broken (`CheckBrokenException`), and an unavailable one is tried again (`CheckUnavailableException`), broken after the last attempt. While execution is unavailable, the claim is kept and the checks start again for up to 5 minutes without using an attempt.
- The system decides from the findings, whatever the verdict of the agent. An accepted finding does not hold a stage and stays visible with the person and the reason.
- What a program printed (`CheckResult.output`) is shown only if the check `secrets` of the same verification found nothing, accepted findings included; `Verifier` decides once every check has run.
- `test-only`, `coverage-gain` and `end-to-end` answer with a `Criterion` and never with a `Finding`, as a person can accept a finding.
- A withdrawn verification, or one claimed again, publishes nothing.
- Accepting a finding needs the approver role `security` in the project of the work item, from the runtime (`SecurityApprovers`), a reason, and a person who did not request the work.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).

## Tests

`./mvnw test -pl asf-quality/asf-quality-core -am` (`VerificationTest`, `EvaluationTest`, `ComparisonTest`, `TrialGraderTest`, `EvaluationSweepTest`, `FindScoreQueryHandlerTest`; real sandboxes in `GoldenTasksIT` of `asf-e2e-tests`).
