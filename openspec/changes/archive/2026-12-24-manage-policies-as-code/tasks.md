# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. Each group leaves `scripts/verify.sh all` green and can be merged alone.

## 1. Assessments keep counts, not code

- [x] 1.1 Replace `ChangedFile` in `Risk` by `AssessedFile` with line counts, and read rows of both earlier shapes. Verify with a test of the mapper, using the JSON mapper of the application, that:
  - a row with counts, a row with the text of lines and a new row give the same assessment;
  - a new row holds no line of the change;
  - tiers, reasons and the evidence of gates are unchanged (`RiskAssessorTest`, `GateTest`).
- [x] 1.2 Verify in `FirstSliceTest` that the list of work items, the risk and the gates of a work item answer when its assessment has the shape from before the review agents.

## 2. Policy versions

- [x] 2.1 Add `Policy` (version, rules, approvals, examples), `PolicyDecision`, the port `PolicyEngine` and `PathRulesEngine` to `asf-governance-core`, and let `RiskAssessor` use them. Verify in unit tests that:
  - every case of `RiskAssessorTest` gives the same tier and reasons as before;
  - required roles follow the final tier, also when an agent raised it;
  - versions compare by number.
- [x] 2.2 Add `MandatoryRules` and the check of examples. Verify that a version is refused, with the pattern or example named, when a protected pattern is missing or below tier 3, when no role is required, when an example gives another tier or other roles, and when there is no example; and that a stricter version passes.
- [x] 2.3 Add `V6__policy.sql`, `persistence.policy` and `PublishPoliciesCommand`, which activates the highest version if none ever was. Verify in a test on PostgreSQL that:
  - all new versions are published or none;
  - changed content of a published version is refused, and changed comments are not;
  - a removed folder leaves its version, active or not;
  - the database refuses to change or delete versions and activations.
- [x] 2.4 Write `config/policies/1.0.0` with the rules of `config/risk.yaml`, the approvals `code-owner: 2` and `security: 3`, and examples for every rule, the default and a large change. Replace `RiskFile` by `PolicyFiles` and `ASF_RISK_FILE` by `ASF_POLICIES_DIR`, publish at startup, and remove `config/risk.yaml`. Adapt `deploy/compose.yaml`, `Factory` and the settings of the tests. Verify in `PolicyFilesTest` (from `RiskFileTest`) and `PolicyPublicationTest` that:
  - the shipped version is valid and becomes active;
  - each invalid file stops the start with the file and the problem named;
  - `ASF_RISK_FILE` and an empty directory stop the start with a message that says what to do.
- [x] 2.5 Assess with the active version, store the version and the required roles, and show `policyVersion` with the risk, the gate and in the provenance. Verify in `FirstSliceTest` and `FindProvenanceTest` that a decision keeps its version after another one is active, that a repeated command gives the stored answer, and that an assessment from before shows no version.

## 3. Comparing and activating

- [x] 3.1 Add `FindPolicyComparisonQuery` over the examples of both versions and the latest assessment of the 500 work items assessed last. Verify in handler tests a weaker tier, a missing role, a stricter result, no difference, a change that could not be read and one that an agent had raised, and on PostgreSQL that only the latest assessment of each work item counts.
- [x] 3.2 Add `ActivatePolicyCommand`, the event `PolicyActivated` and its entry in `AuditEvents`. Verify in handler tests each refusal of the design, the way back to an earlier version, and that of two activations at once one is refused; and in `AuditJournalTest` that the entry names versions and person, without the reason.
- [x] 3.3 Add the calls of the design with their access rules. Verify in `FirstSliceTest` each status code, each role of user including an operator without `security`, and that the next assessment follows an activation without a restart while an open gate keeps its roles.

## 4. The floor of approvals

- [x] 4.1 Let `GateApi.assess` answer with tier and required roles, carry both in the triggers, and apply the roles in `WorkflowInterpreter`. Set `dbos.application.version` to `"9"`. Verify in `WorkflowInterpreterTest`, `DeliveryWorkflowTest` and `WorkflowSerializationTest`:
  - a last stage without a gate, with fewer roles, and with more;
  - a gate before the last stage, a review, and a specification as the last stage;
  - changes requested at a gate that the definition does not have.
- [x] 4.2 Block the work item when no decision can be obtained. Verify in `DeliveryWorkflowTest` that no stage, gate or delivery follows, that the reason is shown, and that `retry` runs the stage again.
- [x] 4.3 Warn at startup about roles of the active policy that no user has. Verify in `WorkflowPublicationTest`.
- [x] 4.4 Give the tests that expect work on `simple@1.0.0` to end without approval a policy that asks only at tier 3, and turn `workThatStartedWithoutAGateEndsWithoutOne` into its opposite under the shipped policy. Add an end-to-end test in which a version is published, compared and activated while a work item runs. Verify with `scripts/verify.sh other-e2e` that the next stage follows it and that the change waits for the new role.

## 5. Documentation

- [x] 5.1 Rewrite "Risk tiers" and "Gates and approvals" in the README, with "To work without gates" and the table of variables, and add how to write, compare, activate and take back a version, the mandatory rules, and the notes on upgrading and going back. Verify that `ReadmeChecksTest` passes and that the example of a policy is read by `PolicyFiles`.
- [x] 5.2 Update the root `AGENTS.md`, and in `docs/requirements/project-structure-and-modules.md` "First slice" and every mention of OPA, Rego and `asf-governance-adapter-opa`. Verify with `grep` that only the original overview and archived changes name them or `config/risk.yaml`.

## 6. Final check

- [x] 6.1 Extend `UpgradeIT` with work on a definition without a gate that is in flight during the upgrade. Verify that it waits for the roles of the policy and finishes after they approve.
- [x] 6.2 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [ ] 6.3 **(owner)** Give a user of the real installation the approver role `security`, and compare a changed version with real past work. Verify that the list of differences is short enough to read and shows what you expected.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
- `set-up-projects` can build its mandatory gates per risk class on the approvals of the policy.
