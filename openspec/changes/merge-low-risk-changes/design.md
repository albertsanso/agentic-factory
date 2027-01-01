# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- `CheckPullRequestCommandHandler` looks at every open pull request at an interval, under a lock for its work item and by one replica. It already reads head, mergeable state, checks and reviews, and returns feedback.
- `PullRequestMerged` completes a work item whoever merged, so no workflow has to know about automatic merging.
- `Follow.deliveredHead` is the commit that holds exactly the delivered change. It is null after a round that merged what people pushed.
- The assessment of a run is stored and never changes. The policy, the class and the approvals of a project can change until the merge, which can come days later.
- `BuildJudge` judges the checks that exist. A check that the platform has not created yet is not missed by it.
- In the shipped policy only documentation and tests have tier 0, everything unknown has tier 2, and **nothing has tier 1**. A change is of tier 1 only under a policy version that says so for its paths.
- The token of the GitHub App has `contents: write`, which is also the right to merge. What has kept it from merging so far is the code and the protection of the branch.
- Acceptance rests on people merging, and `CanaryComparison` uses the same judgement.

## Goals / Non-Goals

**Goals:**

- Each condition is decided by code from stored or freshly read facts, never by what an agent says.
- Anything unknown leaves the merge to a person. Nothing about merging blocks a work item.
- The results of automatic merging are measured by people, and not by the merge itself.

**Non-Goals:**

- Reverting or repairing a merged change. The reviewer submits an intent.
- Updating a branch that is behind. Each update starts all checks again, and on a busy branch this never ends. Where the platform demands it, people merge.
- Path rules for tier 1. Which code is harmless is for the security approvers of a factory to say, in a policy version of their own.
- Turning automatic merging on or off by figures. People decide, with the figures in front of them.
- Changing a workflow version. The setting belongs to the project, and a work item keeps its version.

## Decisions

### 1. Merging is the last step of the look at a pull request

```
 look:  merged? --> closed? --> in review? --> feedback? --> MAY IT MERGE?
                                                                 |
   change delivery: MergeReadiness (pure)                        |
     head = delivered, named checks, people, draft, state  ------+
   governance: AutomaticMergeRule (pure)                         |
     stop, project, tier, approvals, verifications, samples -----+
                                                                 |
        WAITING (checks run)   HELD (reasons)      ALLOWED <-----+
              |                     |                 |
              +--- stored, shown ---+      store grounds, PUT merge(sha)
                                                      |
                                       merged | refused: HELD | no answer: next look
```

The conditions of the platform are judged first, and governance is asked last, right before the request. Both parts return all their reasons and not only the first. The result replaces the one of the look before, in the change set (`merge_outlook`), and is no event: a pull request that waits for weeks would otherwise fill the journal.

The work item must be `IN_REVIEW` and the change set `OPEN`, so a paused one is left alone.

*Alternatives:* a stage or gate `merge` in the workflow, as the overview draws it, which would need new workflow versions and a workflow that waits for checks; GitHub's own auto-merge, which merges by its own rules, could not be stopped within a minute in every repository, and would not notice a new policy.

### 2. Governance decides, at the moment of the merge

`AutomaticMerges.decide(workItemId, runId, digest)` in `asf-governance-api` answers with `ALLOWED` and its grounds (tier, policy version) or with reasons. `AutomaticMergeRule` holds all of it:

| Condition | From |
| --- | --- |
| not stopped | `automatic_merge_switch`, read each time |
| the project allows the tier, and 1 is the highest whatever it says | `Projects` |
| the tier is the higher one of the stored assessment and of `RiskAssessor.replay` with the active policy and the present class | the assessment of this run |
| each role required then or now has approved this digest | decided gates about the change |
| every verification passed, no open finding from `MEDIUM` on | `VerificationRecords` |
| the workflow version of the work item fits | `Workflows.automaticMerge(ref, tier)` |
| fewer than the allowed number of samples wait | own table |

The stored tier is the lower bound because it holds what an agent raised, which a replay leaves out. A missing assessment, or a run that is not the delivered one, is a reason to hold.

`MEDIUM` is stricter than the `fail-on: high` of the shipped workflows: a person who merges sees the medium findings in the description, and here nobody looks.

*Alternative:* trust the assessment of the last stage. It can be weeks old, and the policy may have been tightened for exactly this kind of change.

### 3. Every named check, and none that is flaky

A repository takes part only if `checks` names those that count. Each name must be among the checks of the head, with the conclusion `success`. Without names, a check that has not been created yet cannot be told from one that does not exist, and a merge in that minute would be wrong. `BuildJudge.Judgement` therefore also carries the checks that it saw, and only `PASSED` counts. `FLAKY` holds, since the change itself may have made the test flaky.

The checks ran on a merge with the base branch as it was then. If the base has moved since without a conflict, the merged result was not tested as a whole. That is so for merges by people too; `builds.watch` finds it, and a repository that wants more demands up-to-date branches.

### 4. A person who took part decides

Held if the head is not `deliveredHead`, if `authors` of the change set is not empty, if any review by an account other than a bot has a state other than `APPROVED` (also one that was dismissed, or returned in an earlier round), or if the pull request is a draft. A comment outside a review does not count, as bots and people write those about everything. The description names the ways that do.

There is no waiting time before a merge. Whoever wants to see every change does not allow automatic merging.

### 5. The request and its record

`SourceHost.merge(credential, repository, number, head, method, title, message)` sends `PUT /pulls/{n}/merge` with `sha`, once, with the timeout of 30 seconds that every call has, and never repeats it by itself.

| Answer | Then |
| --- | --- |
| merged | recorded at once, with the commit of the answer |
| 409, the head moved | the next look |
| 405, 403 or 422 | `HELD` with the message of the platform, asked again after an hour or once head or state changed |
| none, 5xx, rate limit | the next look finds out |

Before the request, the change set stores the grounds: head, tier, policy version, checks, time. A merge is *automatic* if the platform names the App as the one who merged (`ownLogin`), both after an answer and when a later look finds it. So a lost answer is recorded correctly, and so is a person who was faster. `PullRequestMerged` gets `automatic` and the grounds as new fields, null in events from before.

`github.merge-method` of a repository is `merge` (the default), `squash` or `rebase`. A merge commit keeps the commits that the provenance finds. The message names the work item (`ASF-Work-Item`), and what agents wrote is not in it.

`mergeable_state` is only used for `dirty`, `draft` and `unknown`. For the others the platform is asked, because `blocked` may also mean a rule that the App can bypass.

### 6. Protected branches

README step 4 tells people to require a review, which also keeps the App from merging. Who wants automatic merging lets the App bypass **that rule only**, and keeps required checks in a rule without exceptions. The README describes both. If they do not, each pull request is `HELD` with the refusal, and nothing else happens.

*Alternative:* an approval by the App. It would look like a person's, and GitHub does not let an author approve.

### 7. The switch

`AutomaticMergeSwitch` of governance only adds rows (`stopped`, actor, time, reason), like `PolicyActivation`; the last one counts, and without one automatic merging runs for the projects that allow it. Since each merge reads it in `decide` right before the request, a stop needs no message to replicas. At most one request is then under way, which ends within 30 seconds.

Stopping needs the role operator or the approver role `security`, and no reason: it must be easy. Lifting needs an operator with `security` and a reason, as for what weakens a project. The project's own setting is the switch for one project.

### 8. The setting of a project

`ProjectSettings` gets `automaticMerge` (`highestTier` 0 or 1, `reviewShare` 1 to 100), null for none. `GET` shows it; a request without the field keeps it, and `{"enabled": false}` removes it. `ChangeProjectCommandHandler.weakening` and the setup cover it.

`AutomaticMergeFit` in `asf-project-workflow-core` is the one rule about workflow versions: the checks `secrets`, `code`, `dependencies` and `tests` in stages, and for tier 1 a stage after the last one whose agent keeps changes. `ProjectChecks` uses it for the project's version, and `Workflows.automaticMerge` for the version of a work item, which can be an older one or that of requests for tests. All shipped versions from `simple@1.2.0` on fit; `tests@1.0.0` too.

*Alternative:* a field of the policy or of risk classes. It would need a new policy version for everyone, and a class can already keep people in by requiring an approval from tier 1.

### 9. Samples

`MergeSample` is an aggregate of governance: one row for each automatic merge, drawn or not (`V10`). A subscription to `PullRequestMerged` draws with `SecureRandom` and inserts unless the work item has a row, so a repeat draws nothing. States: `NOT_DRAWN`, `WAITING`, `PASSED`, `DEFECT`.

Approvers with `code-owner` in the project decide, except for the requester; `Approvers.rolesOf(user, workItem)` answers as for gates. The role is fixed, as its members decide about tier 2. The decision names the merge commit.

The share starts at 100 per cent: trust is earned by reviews that were done, and lowering the share is a decision of a security approver. `asf.automatic-merge.max-waiting-reviews` (10) keeps that from being hollowed out.

### 10. Who wrote the defect

The version that counts is the one that the work item has for the role of `CompiledWorkflow.feedbackStage()`: the stage to which defects return, `coder` in the shipped workflows and `test-writer` for tests. One role, so that a Tester who only added tests does not answer for the code.

`MergeReviewed` leads to a command of agent execution, which stores one row for each work item (`reviewed_change`, `V28`: role, version, defect). `AgentCanaries.figures` counts a work item with a defect as blocked, and `CanarySweep` does the rest. A canary that has ended stays as it ended. For a released version, people see the numbers and decide.

### 11. Figures

`DeliveryFigures` decides: reasons against acceptance come first, as before, with the new `SAMPLE_DEFECT`. Without one, an automatic merge is `ACCEPTED` after the sample `PASSED` and otherwise the new `NOT_REVIEWED`, which is left out of the share and counted in `notReviewed`. `WorkOutcomes` gets the same value, so canaries are compared by the same rule. The results come from `MergeSamples.of(ids)` of governance, in one lookup.

### 12. API

| Call | Who |
| --- | --- |
| `GET /automatic-merging` | everybody who is signed in: running or stopped, and for operators, auditors and security approvers who did it, when and why |
| `POST /automatic-merging/stop` | operators and `security` |
| `POST /automatic-merging/resume` | operators with `security`, with a reason |
| `GET /merge-samples` | those of projects that the caller sees, with `decidable` |
| `GET`, `POST /work-items/{id}/merge-sample` | as the work item; deciding as in decision 9 |

`GET /work-items/{id}/pull-request` gets `automaticMerge` with `state` (`OFF`, `WAITING`, `HELD`, `MERGED`), reasons and grounds. Each path gets a rule in `SecurityConfiguration` and an entry in `SeparationTest`.

Events for the journal: `AutomaticMergingStopped`, `AutomaticMergingResumed`, `MergeDrawn`, `MergeReviewed`.

## Risks / Trade-offs

- [With the shipped policy only documentation and tests merge alone] → That is intended to begin with. The README shows a rule that gives paths tier 1, and the page of the project says what the active policy means for it.
- [Documentation or tests can still do harm: a wrong manual, a test that runs in CI with its secrets] → Reviewer, Security and the checks of the factory run before; a repository whose CI gives secrets to pull requests should not allow it, and the README says so.
- [The App may bypass the review rule, so a bug could merge anything] → One method can merge, only `CheckPullRequestCommandHandler` calls it, an architecture test holds that, and required checks have no exception.
- [Two changes that were tested apart break the base branch together] → See decision 3.
- [A merge can come a few seconds after a person began to read] → A review, a push or a draft holds it; merged work can be looked at all the same.
- [Code owners do not review the samples] → Automatic merging in the project waits, and the overview says why.
- [Acceptance drops out of sight where nobody reviews] → `notReviewed` stands next to the share.

## Migration Plan

1. Replace the control plane. The migrations only add: `governance` `V10`, `project_workflow` `V12`, `change_delivery` `V15`, `agent_execution` `V28`. `dbos.application.version` stays, so no workflow has to finish first.
2. Nothing merges. An operator with `security` names `checks` for the repositories, lets the App bypass the review rule, and allows tier 0 in one project with a share of 100 per cent.
3. To go back, stop automatic merging first, wait a minute and replace the control plane. The earlier release ignores the new columns and never merges. Its figures then count automatic merges as accepted.

## Tried on GitHub (task 7.3, 2027-01-01)

On `albertsanso/demo-app-1-repository`, with one ruleset that requires a review and lets the App bypass it, and one that requires the check `readme` with no bypass. The model was the fake one of the tests; GitHub and the App were real.

- A documentation change at tier 0 was merged by itself (pull requests 20 and 21). GitHub names `asanso-demo-app-1[bot]` as the one who merged.
- `mergeable_state` is `blocked` while the required review is missing: with the required check passed, with it failing, and with one that never reports. It does not tell these apart, so asking the platform is right.
- With `readme` failing, the factory held the merge itself (`CHECK_NOT_PASSED`) and returned the work. The same merge request, sent as the App, was refused with HTTP 405, `Required status check "readme" is failing`.
- With a required check that the factory does not name and that never reports, the factory asked, GitHub answered 405 and the pull request was `HELD` (`REFUSED`).
- What differed: the message has the rule on lines after `Repository rule violations found`, and the factory showed only the first. The GitHub adapter now keeps up to 5 lines of a refusal of a merge.
