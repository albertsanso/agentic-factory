# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- `WorkflowCatalogue` and `FindCurrentWorkflowQuery` choose the workflow of new work by its result: `CHANGE` for intents, `REVIEW` for reviews. Requests for tests result in a change too, so the result cannot choose any more.
- `exit` criteria need `rework`, which must name an *earlier* stage. A stage cannot return to itself.
- `CoverageCheck` already measures the total coverage of the base (stored per commit) and of the change, but only reports a drop. `min-coverage` looks at changed files that are not tests, so a change of tests always meets it.
- A coverage build that ends with an error is a check that cannot run (`CheckBrokenException`), which blocks the work item. A failing test does exactly that.
- `Verifier` counts only the findings of the agent whose stage has the criteria. Findings of `report@2.0.0` are already part of the text that later agents and the pull request get.
- No endpoint shows the reports of agents; without a pull request, only the database has them.
- A round after feedback starts from what the branch holds, commits of people included.
- Patches are written with `--no-renames`: a moved file is one deleted and one created.

## Goals / Non-Goals

**Goals:**

- That only tests change is enforced by the factory, not by a prompt.
- Reuse work items, rounds, gates, delivery and follow-up as they are, without a new step in a durable workflow.
- One way to choose a workflow per kind of work, which `triage-builds` can use too.

**Non-Goals:**

- Coverage per path. Reports name files relative to source folders, so matching them to a requested path is unreliable.
- Detecting by rule that a test is meaningless; an agent judges that.

## Decisions

### 1. The kind of work chooses the workflow

`asf-project-workflow-api` gets `WorkKind { INTENT, REVIEW, TESTS }`, and `Workflows` answers `current(WorkKind)`, empty if that kind has no workflow. It replaces `currentReview()`; `current()` stays for intents, which always have one. The catalogue maps each kind to its setting, the result it needs and whether it may be missing.

`ASF_TESTS_WORKFLOW` (`asf.tests-workflow`, default `tests`) names the new one. Without a file for it, the control plane starts and refuses requests, as for reviews: installations with their own `config/workflows` keep working.

*Alternative:* a third result, `tests`. How the work ends is the same as for `simple`, so interpreter and delivery would have to treat two results alike.

### 2. Two stages: one writes, one judges

```yaml
workflow: tests
version: 1.0.0
stages:
  - id: write
    agent: test-writer
  - id: check
    agent: test-reviewer
    rework: { stage: write, max-rounds: 3 }
    exit:
      checks: [secrets, code, dependencies, tests, test-only, coverage-gain]
      fail-on: high
    gate:
      return-to: write
      approvers: { code-owner: 2, security: 3 }
```

```
write --> check --> criteria --> gate (tier 2 on) --> pull request
  ^         |          |            |
  +---------+----------+------------+   defects, unmet criteria, requested changes
```

The second stage gives the criteria a place to return to, and an agent that judges what no rule can: whether the tests would fail if the code were wrong. `test-reviewer` has `changes: discard`, so what is checked is what `test-writer` left. Tests are tier 0 in `config/risk.yaml`, so normally nobody is asked before the pull request; a large change or a tier raised by an agent opens the gate.

*Alternatives:* a stage that may return to itself, which changes a rule of all workflows and leaves the tests unjudged; the roles `tester` and `reviewer`, whose prompts speak of the change of a Coder, and whose new versions would also change `simple`.

### 3. Two new checks that are criteria and not findings

`QualityCheck` gets `TEST_ONLY` and `COVERAGE_GAIN`, written `test-only` and `coverage-gain` (`label()` must turn `_` into `-`). They are named in `checks` like the others, so neither the definition nor the tables get a new field.

They answer with a `Criterion` and never with a `Finding`. A person with the role `security` can accept a finding, and so could let product code through. `Verifier` writes no line "no open finding" for them.

At startup, `asf.tests-workflow` is refused unless it results in a change, a stage has `test-only`, and no agent of a later stage keeps its changes. This is checked for the configured workflow only: others may use the check as they like.

### 4. What counts as test code

A file is test code if it matches `paths` of a rule in `tests`, or the new optional list `test-code` of `config/quality.yaml`, which is for what is no test itself: `["**/src/test/**"]` in the shipped file. Without the key, the paths of the rules decide alone, so a file from before stays valid.

Every file of the patch counts, deleted and binary ones too. What is not `ordinary` (a link or a submodule) is never test code. Build files are not test code: a new test dependency needs a person, and the sandbox usually could not download it.

*Alternative:* the rule `tests` of `config/risk.yaml`. It says how much scrutiny a file needs, and an installation may change it for that reason without thinking of this check.

### 5. Commits of people do not count

A person may push product code to the branch. `test-only` therefore ignores a file whose `ChangedFile` equals the one in the last imported change of the work item. A parsed binary file holds no lines, so the resulting blob and mode must be the same too. `StageResults` gets `importedChange(workItemId)` for that; `RunApi.importChange` stores it already. If the agent edits the same file further, it differs and holds the stage.

After a conflict was imported, a product file with conflict markers can only come from such a commit. The agent cannot resolve it without changing it, so the rounds run out and the work item blocks. That is right: people changed that file and people resolve it.

### 6. The gain compares the whole repository

With `coverage-gain`, `CoverageCheck` measures the base first, then the change, and requires a higher percentage. It shows both as covered and total lines and percent, as a small gain disappears in a rounded percentage of a large repository.

| Base build | Build with the change | Result |
| --- | --- | --- |
| fails or no report | not run | cannot run: blocks |
| succeeds | fails or exceeds its time | not met: back to `write` |
| succeeds | succeeds, not higher | not met: back to `write` |
| succeeds | succeeds, higher | met |
| not run | empty change | met |

The second row is new: with a base that builds, a failing build is a result and not a check that did not run. Without `coverage-gain`, everything stays as it is. The output of the build is still not repeated, as it may hold secrets; the agent runs the tests itself.

An empty change meets the criterion, because the only honest result may be a defect. `test-reviewer` returns an empty result without a reason.

The startup rule that a workflow for intents with `min-coverage` needs measurable repositories covers `coverage-gain` too. For the workflow for tests, each request is checked instead, so one repository without settings does not stop the others.

### 7. Defects are findings of a successful run

`test-writer` produces `report@2.0.0`, ends with `done`, and lists each defect of the product code in `findings`, with the test that shows it in `output`. It removes that test from the change. The findings hold nothing, as its stage has no criteria, and reach `test-reviewer` and the pull request with today's code.

The outcome `defects` would block, as `write` has nothing to return to; the prompt says so. `test-reviewer` uses `defects` for bad tests, and is told to check the claimed defects.

*Alternatives:* delivering the failing test, which turns the pull request red and starts a round that cannot succeed; delivering it disabled, which `tests` flags and which hides the defect in the code; a new version of the report type with a field for defects, which nothing here needs.

### 8. The request

```
POST /test-generations {repository, path, notes?}
  | path relative, no "..", no control characters, at most 200 characters --> 400
  | repository configured                                                 --> 400
  | workflow for tests, coverage of the repository configured             --> 409
  | repositories cannot be read                                           --> 503
  v
work item RECEIVED, event IntentReceived, workflow tests@...
```

The use case is in `asf-work-management-core`. It asks `asf-quality-api` through a new interface `CoverageSupport.measures(repository)`; quality already uses work management through its `api`, and neither `api` uses the other, so there is no cycle. The factory writes the text of the intent, `Raise the test coverage of <path>` followed by the notes, and its first line becomes the title of the pull request.

It records `IntentReceived`, as nothing has to be prepared before the first stage. The orchestrator therefore needs no new event or step, and `dbos.application.version` stays.

### 9. Reading the reports

`GET /work-items/{id}/reports` in `asf-agent-execution-rest-api` answers with the latest report of each stage, from the query behind `StageResults.agentReports`: stage, role, text and findings. It has the access rule of `GET /work-items/{id}/verifications`.

### 10. The coverage in the pull request

`VerificationRecord` gets the criteria, and `PullRequestDescription` a section `Coverage` with the measured value if `coverage-gain` was checked. It stands with the findings of the checks, apart from the words of agents.

## Risks / Trade-offs

- [Tests that raise the number and check little] → `test-reviewer`, and people merge every pull request. How good the tests are is for `evaluate-agents` to measure.
- [A defect is claimed that is none] → It is reported as written by an agent, `test-reviewer` checks it, and nothing is changed because of it.
- [A flaky test makes the build with the change fail] → It costs a round and is wrongly put down to the new tests; the limit of rounds holds.
- [Two builds, each up to 10 minutes, per round] → The base is measured once per commit and stored.
- [Leaving out a failing test in a later round is flagged by `tests` as a removed test] → Severity medium, so it holds nothing and is shown to people, for whom it is true.
- [Repositories of languages without a rule in `tests`] → No file is test code until `test-code` or a rule names it, so work blocks after its rounds. The README says to add it with the coverage settings.
- [A gain elsewhere hides that the requested path gained nothing] → `test-reviewer` compares the tests with the request.

## Migration Plan

1. Deploy `config/workflows`, `config/agents` and `config/quality.yaml` with the new release. The first start publishes the workflow and the two agents.
2. An installation with its own `config/workflows` adds `tests-1.0.0.yaml` to offer requests for tests.

To go back, first let such work end or cancel it: the old release does not know the two checks. Then remove `tests-1.0.0.yaml`, the two roles and the key `test-code`, and deploy the old release.
