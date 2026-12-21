# Design

## Context

See proposal.md - Why. What exists today and shapes the approach:

```
 RunCompleted --> stageSucceeded: assess risk --> gate? --> next stage | deliver | done
 DefectsFound --> defectsFound:   rounds left? --> rework.stage, else block
```

- A `DeliveryWorkflow` performs one transition and ends; nothing waits inside it. The outbox relay has one thread, so an event handler must not take minutes either.
- `FinishRunCommandHandler` collects the changes of every run that opened a sandbox, whatever its role. An agent with `run_command` can therefore always change the code.
- A report is `report@1.0.0`: Markdown and `defectsFound`. Agents see all earlier reports through `StageReports.history`; gates and pull requests see the latest of each stage.
- A sandbox runs the image of its repository, without network unless `egress` lists hosts, and a command runs for at most 10 minutes.
- `PatchReader` in `asf-governance-core` is the strict reader of collected patches. It gives paths and counts, no lines.
- `docs/requirements/project-structure-and-modules.md` plans `asf-quality` for findings and evals.

## Goals / Non-Goals

**Goals:**

- What blocks a change rests on facts that the factory collected, not on whether an agent chose to run a tool.
- A scan that did not run is never taken for a clean one.
- One shape of finding for agents and tools, which `assist-on-pull-requests` and `merge-low-risk-changes` can use.
- Work that started with `simple@1.0.0` or `1.1.0` finishes as before.

**Non-Goals:**

- Tracking one finding across rounds (opened, fixed, reopened). A finding is open if the latest verification of its stage has it.
- Findings that the repository had before the change.
- Raising the risk tier because of a finding: the gate shows them.
- Running stages in parallel (`run-tasks-in-parallel`), evals (`evaluate-agents`), policies in Rego (`manage-policies-as-code`), or comments on lines of a pull request (`assist-on-pull-requests`).
- Refreshing the vulnerability data by itself.

## Decisions

### 1. Checks after `test`, then review, then security, then the gate

```
 implement --> test --> [checks] --> review --> [exit] --> security --> [exit] --> gate --> deliver
     ^           |          |           |          |           |           |
     +-----------+----------+-----------+----------+-----------+-----------+   rework, 3 rounds in all
```

```yaml
workflow: simple
version: 1.2.0
stages:
  - id: implement
    agent: coder
  - id: test
    agent: tester
    rework: { stage: implement, max-rounds: 3 }
    exit:
      checks: [secrets, code, dependencies, tests]
      fail-on: high
  - id: review
    agent: reviewer
    rework: { stage: implement, max-rounds: 3 }
    exit: { fail-on: high }
  - id: security
    agent: security
    rework: { stage: implement, max-rounds: 3 }
    exit: { fail-on: high }
    gate:
      return-to: implement
      approvers: { code-owner: 2, security: 3 }
```

`exit` is optional. `fail-on` is `low`, `medium` or `high`; `checks` and `min-coverage` (a percentage) are optional. `exit` needs `rework`, because unmet criteria must lead somewhere. The checks come first because they are cheap and their findings help the two agents. `review` and `security` change nothing (decision 2), so what the checks saw is what the gate approves and delivery pushes: the digest is the same. The count of rounds stays one per work item, as today, so three stages share the three rounds.

*Alternative:* the scans as a stage without an agent. Rejected: a stage is a run everywhere (work items wait for a run, a retry requests one), and exit criteria are needed in any case.

### 2. The changes of a reviewing agent are discarded, not its tools

`agent.yaml` gets `changes: collect | discard`, `collect` by default and part of the published version. For `discard`, `FinishRunCommandHandler` stores the report and never asks the sandbox for changes, so the latest change set stays that of the Tester. `reviewer@1.0.0` and `security@1.0.0` ship with `discard` and the tools `read_file` and `run_command`: they can diff, search and run tests in a sandbox that is thrown away.

*Alternative:* only read tools, or a read-only workspace. Rejected: a build writes files, `run_command` is how an agent searches, and a list of allowed commands can be evaded. Discarding is enforced in one place outside the sandbox.

### 3. `report@2.0.0` carries findings

`output` and `defectsFound` stay, plus `findings`, a list of `{severity, category, path, line, problem, consequence}`. `severity` is `low`, `medium` or `high`; `line` is 0 for a whole file. The type keeps its name, so every reader of `report` works, and only the new roles produce version 2. `ArtifactContents.reportText` adds the findings as text after `output`, so the Coder, gates and pull requests get them without another path. The text of a `DefectsFound` outcome is made the same way. The schema stays within what the model's output format supports (every field required, no numeric or length limits); the control plane checks the rest and fails the run with the reason.

If the agent answers `defects`, the work returns at once, whatever the severities. If it answers `done` with a finding at or above `fail-on`, the exit criterion returns it: the system decides, not the verdict of the agent.

### 4. A verification waits like a gate does

```
 RunCompleted --> stageSucceeded: assess risk; stage has exit? --> VerificationApi.request(eventId, run, exit) --> ends
                                                                          |  quality.verification: PENDING
 VerificationSweep (threads of its own, lease) --> sandboxes, scans, policy --+
                                                                          |  one transaction: result, artifact, event
 StageVerified --> stageVerified:  passed  --> gate | next stage | deliver | done
                                   failed  --> as defects: rework or block
                                   broken  --> block with the reason
```

`WorkflowInterpreter` gets `Trigger.StageVerified` and `Action.VerifyStage`; a stage without `exit` goes on as today. The verification ID is the event ID, so a repeat requests nothing twice. The work item keeps waiting for the same run and stays `IN_PROGRESS`: pause, cancel, merge and late events work through the guards that exist (`awaits(run)`). `cancelled` also withdraws a pending verification.

The sweep claims a row with a lease that it renews between steps, at a fixed rate and on its own executor (2 at a time by default). An unavailable sandbox is tried again, up to 3 attempts; then, or at once for a rejected request, the result is `BROKEN` and the work item is blocked with a reason that names the check. A retry runs the stage again, as for any blocked stage.

*Alternative:* the scan in a step of the workflow, or in an event handler. Rejected: the first keeps a workflow open for minutes, which holds up every upgrade, and the second stops all event delivery.

### 5. New context `asf-quality`, inside the control plane

`-api` (`VerificationApi` for the orchestrator, `VerificationRecords` for governance and delivery, `StageVerified`, `FindingAccepted`), `-core`, `-persistence` (schema `quality`), `-adapter-api`, `-rest-api`, and `asf-quality-scanner` (decision 6). `core` uses the `api` of agent execution (change and reports), execution (sandboxes), knowledge (artifacts) and work management (repository, requester). Governance and change delivery use `asf-quality-api`; quality uses neither, so there is no cycle.

The result is an artifact `check-report@1.0.0`: `output`, the findings of the checks, and each criterion with its required and measured value. `quality.verification` holds the state, the counts and the ID of the artifact, not the findings again. `StageReports.history` includes `check-report`, so later runs read it as a report of `factory-checks`; `StageReports.reports` does not, so the latest report of a stage stays that of its agent.

`PatchReader` and `ChangedFile` move to `asf-platform-kernel`, next to `Patch`, and also give the added and removed lines with their numbers. Two contexts need them, and a second reader of the same patch could disagree with the one that computes the tier.

### 6. The scanners run in an image of their own that reports facts; the control plane judges

```
 control plane --create(purpose SCAN)--> execution: image asf/scanner, no network, same limits as a sandbox
      |                                     checkout + change
      +--run "asf-scan"-------------------> gitleaks, opengrep, osv-scanner, readers of build files (base and change)
      <--one JSON document (facts)----------+
 policy: only added lines, severities, allowed registries and licences, accepted findings --> findings
```

`SandboxSpec` gets a `purpose` (`WORK` if absent); for `SCAN`, execution takes the image from `asf.sandbox.scanner-image` and ignores the `egress` of the repository. `asf-scan` is `asf-quality-scanner`, a plain Java program like `asf-execution-egress-proxy`: it runs the tools, compares the base commit with the change, and writes one JSON document of a versioned form. Untrusted build files are parsed there and not in the process that holds the state.

| Check | Tool | Notes |
| --- | --- | --- |
| `secrets` | Gitleaks | always redacted: the value is in no finding, event or log |
| `code` | Opengrep with rules pinned in the image | the engine is LGPL; the licence of each rule set must allow our use |
| `dependencies` | OSV-Scanner offline, plus our readers of `pom.xml` and `package-lock.json` for the source | vulnerabilities only of new or updated packages |
| `tests` | none: from the patch, in the control plane | decision 7 |

The change must not switch off its own scan. Inline markers (`gitleaks:allow`, `nosem`) are ignored, every tool gets its settings from the image, and `asf-scan` scans a copy without `.gitleaks.toml`, `.gitleaksignore`, `.semgrepignore` and `osv-scanner.toml`: Gitleaks reads its ignore file from the scanned folder even when another is given. A tool that fails, a document that is cut or breaks its form, or a missing scanner image makes the verification `BROKEN`, never clean.

Versions are pinned by digest or checksum in `deploy/Containerfile`, and the vulnerability data is downloaded when the image is built. The check report names its date, and `config/quality.yaml` sets the age (30 days) from which each verification has a `medium` finding about it.

*Alternatives:* the Security agent runs the scanners: rejected, because it could skip them or misreport. Scanners in the image of each repository: rejected, because each project would have to install them, and the change could replace them.

### 7. `config/quality.yaml` holds the policy

```yaml
max-vulnerability-data-age: 30d
dependencies:
  registries: [repo.maven.apache.org, registry.npmjs.org]
  licences: [Apache-2.0, MIT, BSD-2-Clause, BSD-3-Clause, ISC, EPL-2.0]
tests:
  - paths: ["**/src/test/**/*.java"]
    test: '@(Test|ParameterizedTest|RepeatedTest|TestFactory)\b'
    disabled: '@(Disabled|Ignore)\b'
    assertion: '\b(assert\w*|verify|fail)\s*\('
```

The control plane reads it at startup and does not start with an unknown key or an invalid pattern, like `config/risk.yaml`.

- **Dependencies.** Each new one is a finding with source and licence: `low` if both are allowed, `medium` if the licence is not allowed or not known or the source cannot be determined (an ecosystem without a reader), `high` if the source is a registry that is not allowed, a URL or a Git repository, or if it has a known vulnerability of high or critical severity.
- **Licences.** OSV-Scanner takes them from deps.dev over the network, which would tell a third party the names of the packages, internal ones too. So by default the scanner has no network and uses the licences that the change itself holds (`package-lock.json`); the others are `unknown`. Operators who accept the disclosure set `asf.sandbox.scanner-egress: [api.deps.dev]`, through the proxy that exists.
- **Weakened tests.** `medium` for a deleted test file, a removed test, a removed assertion or a new marker that disables one. A line that is added again unchanged elsewhere in the change was moved, and does not count. The change is compared with the base commit and with the change set that the previous round of the stage left, so that a Coder who deletes the test of the Tester is noticed. `medium` does not stop the work, because deleting a test can be right: the Reviewer sees the finding, must judge it, and the gate shows it.

### 8. Coverage is measured by the factory, where a repository says how

```yaml
my-service:
  coverage:
    command: [mvn, -q, -o, verify]
    report: target/site/jacoco/jacoco.xml
    format: jacoco          # or lcov
```

With `min-coverage` or the check `tests`, and a repository with `coverage`, the verification starts a fresh sandbox of the repository's own image, applies the change, runs the command and reads the report through a new `SandboxApi.readFile` (raw, limited by `ASF_MAX_CHANGE_SIZE`, as a report can exceed the 2 MB of command output). The measured value is the line coverage of the changed files that the report names; changed source files that it does not name are a `low` finding. The coverage of the base commit is measured once and kept per repository, commit and command; a lower total is a `medium` finding.

A definition with `min-coverage` cannot be met without a measurement. If it is the one that new work gets, the control plane does not start while a repository has no `coverage`, and names it; older work is blocked with the same reason. The shipped definition has no `min-coverage`, as no default command fits every repository.

*Alternative:* take the number from the Tester. Rejected: it is a claim.

### 9. A false positive can be accepted, by the right person

Without a way out, a false alarm uses up the rounds and blocks the work for good. `POST /work-items/{id}/accepted-findings` takes the fingerprint and a reason, from a user with the approver role `security` who did not request the work. The fingerprint is a hash of check, rule, path and the text of the line, so it survives moved lines but not another value. It holds for one work item. The finding stays visible as accepted, with the person and reason, and no longer counts for `fail-on`; `FindingAccepted` goes to the audit journal. The person then retries the work item. Findings of agents have no fingerprint: a person answers the blocked work item, and the agent judges again with the answer, as today.

`GET /work-items/{id}/verifications` shows results with fingerprints, to whoever may read the work item.

*Alternative:* a list in `config/quality.yaml`. Rejected: it needs a restart for each case, applies to all work, and does not say who decided.

## Risks / Trade-offs

- [Cost and time grow: two more runs per round, and a full loop of four rounds is 16 runs against a default budget of 40 USD per work item] -> The checks run before the paid reviews; the budget stops the work as today. Measure with `SmokeIT` before changing the default.
- [Reviewer and Coder disagree without end] -> The shared limit of 3 rounds, and then a person. The prompt asks for `defects` only for what harms, not for taste.
- [The change is instructed to mislead the reviewing agents] -> They have no way to change it, the checks do not depend on them, and people decide from tier 2.
- [SAST misses a line that became unsafe through a change elsewhere] -> Accepted: reporting only added lines keeps old findings out. The Security agent reads the context.
- [The build of the change can forge its own coverage report] -> Accepted for a quality signal; the Reviewer sees the change of build files, and coverage is never the only criterion.
- [Patterns for tests are language-specific and can be fooled] -> They only flag. Java ships; other languages are configuration.
- [Coverage builds longer than 10 minutes] -> `BROKEN` with that reason. Raising the limit of commands is a change of its own.
- [`asf/scanner` is a new supply-chain risk] -> Pinned versions with checksums, no network, no credentials, and only its JSON is trusted, after validation.
- [A scanner sandbox left by a crash] -> It ends with its lifetime, like every sandbox; each attempt has its own ID.

## Migration Plan

1. Build the images, `asf/scanner` included, and set `ASF_SANDBOX_SCANNER_IMAGE` for execution.
2. Replace execution first (it accepts the old `SandboxSpec`), then the other processes with `deploy/upgrade.sh`. The steps of `stageSucceeded` and `cancelled` change, so `dbos.application.version` changes and open workflows must finish first; the script waits for that.
3. The first start creates the schema `quality`, adds columns for `exit` and `changes`, and publishes the new types, agents and `simple@1.2.0`. Work in progress keeps its version.

To go back to the old process only, remove `config/workflows/simple-1.2.0.yaml` and restart: new work gets `simple@1.1.0`. To go back to the old release, work that started with `simple@1.2.0` must be done or cancelled first, as the old release would ignore its exit criteria; then finish the open workflows and redeploy.

## Open Questions

- Which Opengrep rule sets to pin. It changes the image and its tests, not the design; the licence of each set must be checked, as the rules that Semgrep maintains may be used internally but not redistributed.
