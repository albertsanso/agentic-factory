# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- `RiskFile` of the control plane reads `config/risk.yaml` at startup into `RiskRules`, and `RiskAssessor` (`asf-governance-core`) applies them. `RiskAssessment` is stored once per run and never changes.
- Who approves is in the gate of a stage. `WorkflowInterpreter.gateOrAfter` opens a gate for `gate.rolesAt(tier)`, or goes on if there is no gate or no role. `DeliveryWorkflow` gets the tier from `GateApi.assess` in a DBOS step, whose output is stored.
- Every way to `Action.Complete` passes `gateOrAfter` of the last stage, or the approval of the gate that it opened.
- Agent versions have the life that policies need: published at startup from folders, never changed, released by a person, with an insert-only table of releases (`AgentRelease`, `ReleasedVersionsJdbc`).
- Tool rules are part of each agent version, and `tool-governance` says what happens when a call cannot be admitted. The draft of this change had a requirement about that; it is gone, as it contradicted that spec.

Two defects of today stand in the way, because the comparison reads stored assessments:

- Since `add-review-agents`, `Risk.files` holds `ChangedFile` of the kernel, which has the text of every added and removed line. So `governance.risk_assessment.risk` holds a copy of the code of each change.
- Rows from before that have `addedLines` and `removedLines` as numbers and no `created`. A default `JsonMapper` cannot read them into today's `Risk` (tried: `MismatchedInputException`), and the list of work items reads the latest assessments.

## Goals / Non-Goals

**Goals:**

- Tier and required roles of a change come from one policy version, in one decision that is stored with the run.
- The orchestrator and definitions can add approvals, and cannot remove one.
- A policy author sees the effect on real past work before it applies.

**Non-Goals:**

- Conditions other than paths, file kinds and size, such as coverage or the kind of work.
- Pinning a policy to a work item. A stricter policy should reach work in progress.
- Editing or publishing policies through the API. Files are reviewed in pull requests.
- More than one policy at a time.

## Decisions

### Built-in rules behind a port

The outbound port `PolicyEngine` (`domain.port`) answers a policy and the files of a change with a `PolicyDecision`: tier, reasons and required roles. `PathRulesEngine` in the root package of core implements it with what `RiskAssessor` does today. `RiskAssessor` keeps what is no policy: a patch that cannot be read is tier 3, and an agent's claim can only raise the tier. The roles are looked up after the claim, for the final tier.

The owner chose this. Security officers read YAML more easily than Rego, and no rule needs more than paths and numbers.

Alternatives:

- **OPA as a server**, as the target structure plans. A sixth process with its own identity, and an outage of it would stop every transition.
- **OPA compiled to WebAssembly in the JVM.** No process, but a compile step, a young library and Rego for rules that are lists of paths.

### One folder per version

```
config/policies/1.0.0/policy.yaml
config/policies/1.0.0/tests.yaml
```

```yaml
# policy.yaml: the keys of risk.yaml, and the approvals
default-tier: 2
large-change: { lines: 500, tier: 2 }
rules:
  - { name: ci, tier: 3, paths: [".github/**", "**/Jenkinsfile", "**/.gitlab-ci.yml"] }
approvals:
  code-owner: 2
  security: 3
```

```yaml
# tests.yaml
tests:
  - name: a workflow of CI
    files: [.github/workflows/build.yml]
    lines: 10          # optional, 1 per file otherwise
    tier: 3
    approvals: [code-owner, security]
```

- `approvals` holds the lowest tier per role, as gates do, so a higher tier never asks fewer. Tiers 1 to 3 are allowed: tier 0 means that nobody needs to look. `requester` is refused.
- Unknown keys, duplicate keys and missing files stop the start, as today. `PolicyFiles` replaces `RiskFile`.
- The content is compared as parsed, tests included, so comments can change.
- The shipped `1.0.0` has the rules of `config/risk.yaml` and the roles of the gate of `simple@2.0.0`, so nothing changes for work with gates.

Alternative: **the policy in the database, edited through the API.** It would need its own review; pull requests have one.

### Mandatory rules are code, checked on the text of patterns

`MandatoryRules` in core lists the patterns that the shipped file has today under `ci`, `infrastructure` and `policy-and-ownership`. A version must have each of them, letter for letter, in a rule of tier 3, and at least one role in `approvals` (each then holds at tier 3). Otherwise it is refused, naming the pattern.

Checking only examples would not do: a rule for exactly the example path would pass. Deciding whether one pattern covers another is hard to get right, and comparing text is not. The price is that a broader pattern does not replace a listed one; the author keeps both.

The list is checked when a version is published and again when it is activated. A later release can add to it without stopping the start because of an active version from before; its notes must say so.

Alternatives:

- **A file `mandatory.yaml`.** The same pull request could change both.
- **Always add the mandatory rules to those of the version.** Then the file would not say what applies.

### Publication, activation and the first start

`PublishPoliciesCommand` runs in `publishDefinitions` of `WorkflowConfiguration`, before the agents. It checks every version, its tests and the mandatory rules, and publishes all new ones or none. If nothing was ever activated, it activates the highest version, with `system` as the actor.

`ActivatePolicyCommand(version, against, reason, actor)` follows `ReleaseAgentVersionCommandHandler`:

- The actor needs the approver role `security` (`Approvers.rolesOf`). The name is fixed in core: a setting for it would be a way around it. An auditor cannot have approver roles, so activating stays with requesters and operators who have it.
- `against` must be the active version, so that nobody activates on the strength of an outdated comparison. The activation has a sequence number as its key; of two at once, one is refused.
- `reason` is required, also on the way back to an earlier version.

It records `PolicyActivated(version, previous, actor)`, which `AuditEvents` maps without the reason, as for agents. Its first activation by the system is an entry too.

The active version is read from the database at each assessment, so an activation needs no restart.

### The comparison replays stored assessments

`FindPolicyComparisonQuery(version)` evaluates the active version and the asked one on:

- the examples of both versions, and
- the latest assessment of each of the 500 work items assessed last.

An assessment holds the paths, kinds and line counts of its files, which is all that the engine needs. The answer lists only what differs, with both results, and `weaker` where the tier is lower or a role is missing. Claims of agents are left out on both sides: a claim is stored only where it raised the tier, so it cannot be replayed under other rules. A change that could not be read is compared as tier 3.

500 is a constant. Nobody activates more often than now and then, and evaluating takes milliseconds per change.

Alternative: **a fixed set of examples only.** It shows what the author thought of, not what the policy does to the team's work.

### Assessments keep counts, not code

`Risk.files` becomes a list of `AssessedFile(path, deleted, binary, ordinary, addedLines, removedLines)`, a type of core, which is the shape that rows had at first. The mapper in `persistence.riskassessment` reads both shapes into it: numbers as they are, lists as their size. `Evidence` needs no more than this.

Rows with code keep it. A migration would have to parse JSON in SQL, which fails for a text with `\u0000`, and the same code is kept as an artifact anyway. This group can ship before the rest, and should.

### The floor of approvals is applied after the last stage

`GateApi.assess` answers with `Assessment(tier, requiredRoles)`. Both come from the stored assessment, so a repeated step decides the same. `Trigger.StageSucceeded` and `StageVerified` carry the roles, and `gateOrAfter` opens a gate for

- the roles of the stage's own gate at that tier, and
- if it is the last stage of a definition that results in a change, and its gate is not for the requester, the roles of the policy.

```
 stage succeeded -> criteria met -> last stage? --no--> gate of the definition, as today
                                        |
                                       yes
                                        v
                    roles = definition's at this tier + policy's at this tier
                                        |
                          none -> complete      some -> open gate
```

Changes requested at a gate that the definition does not have return to `feedbackStage()`, where feedback from the pull request goes too: the stage that writes the code.

Only the last stage counts, because a later one can change what was approved, and because an approval counts only for its gate. A definition whose gate comes earlier asks twice; the README already says to put it last.

Alternatives:

- **Refuse definitions without the gate at startup.** Work that has started keeps its definition, and an activation can come at any time.
- **Refuse in change delivery.** The work item would be stuck with nobody asked, and repositories without delivery would not be covered.

### Without a decision nothing goes on

If `assess` still fails after the attempts of its step, the transition blocks the work item with the reason, instead of ending in an error that nobody sees. `retry` runs the stage again. If the database is down, the workflow itself cannot go on either, and DBOS recovers it.

### Storage

`V6` of the schema `governance`:

| Table | Content |
| --- | --- |
| `policy_version` | version, content as JSON, time of publication |
| `policy_activation` | sequence, version, version before, actor, time, reason |
| `risk_assessment` | new columns `policy_version` and `required_roles`, null in rows from before |

Triggers refuse updates, deletions and truncation of the two new tables, as for decisions of gates. A gate finds its policy version through the assessment of its run. An assessment without roles, from before the upgrade, requires none beyond the gate of the definition.

### API

| Call | Who | Answer |
| --- | --- | --- |
| `GET /policies` | every user | Versions, newest first, and the active one |
| `GET /policies/{version}` | every user | Rules, approvals, examples and the mandatory patterns; 404 if unknown |
| `GET /policies/{version}/comparison` | every user | Differences to the active version |
| `GET /policy-activations` | every user | Who activated what, when and why, newest first |
| `POST /policy-activations` | requester, operator | Body `version`, `against`, `reason` |

The domain asks for the role `security`. The `POST` answers 400 for a missing field, 403 without the role, 404 for an unknown version, and 409 if `against` is not active, `version` already is, or a mandatory rule is broken. `GET /work-items/{id}/risk` and `GET /gates/{id}` get the field `policyVersion`, null if not known.

## Risks / Trade-offs

- [Work without gates now waits at tier 2, and an installation with one user cannot approve it] → Release notes and README say it first. Before the upgrade such an installation can write its `1.0.0` with `approvals: { security: 3 }`; tier 3 always needs a second person, which is the point of the change.
- [A team edited `config/risk.yaml` and loses its rules] → With `ASF_RISK_FILE` set, the control plane does not start and says where the rules go. An edit of the file in place shows as a conflict when the release is merged.
- [One security approver can weaken the policy alone] → The files went through a pull request, the comparison marks what gets weaker, and the journal names the person. The requester still never approves their own change.
- [Nobody has the role `security`] → The first version is active without anyone; changing it needs the role, and the log warns at startup.
- [The latest assessment of a work item may be of a stage without changes] → It is of the whole change of the work item, not of the stage.
- [A listed pattern looks redundant and is removed] → The start names it, and `GET /policies/{version}` shows the list.

## Migration Plan

1. Let the open workflows finish, as `dbos.application.version` becomes `"9"`: the output of the step `assessRisk` changes. `deploy/upgrade.sh` waits for that.
2. Before that, move own rules from `config/risk.yaml` to `config/policies/1.0.0/policy.yaml` with `approvals`, adapt `tests.yaml`, and remove `ASF_RISK_FILE`.
3. Replace the control plane only. The first start adds the tables and activates the highest version. Work in progress is held to it from its next stage on.

To go back, decide or cancel the open gates of work whose definition has none, let the open workflows finish, restore `config/risk.yaml` and deploy the old release. Tables and columns can stay. The old release can read the assessments of the new one only if it knows `AssessedFile`, which is a reason to ship group 1 on its own first.
