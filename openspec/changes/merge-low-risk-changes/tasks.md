# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and registers new handlers in `BusConfiguration`. Each group leaves `scripts/verify.sh all` green and can be merged alone. Until group 4 nothing can merge, and the setting of group 1 is not offered in the README or the portal.

## 1. The setting of a project

- [ ] 1.1 Write `AutomaticMergeFit` and `Workflows.automaticMerge(ref, tier)`, as in decision 8. Verify in a unit test with every shipped workflow version at tiers 0 and 1, a version without one of the four checks, one whose last stage keeps its changes, and an unknown version
- [ ] 1.2 Add `automaticMerge` to `ProjectSettings`, `ProjectOutline` and `ProjectView` with `V12`, and to the differences that `Project` records. Verify in `ProjectTest` the limits of tier and share and the recorded change, and in the persistence test that rows from before have none
- [ ] 1.3 Cover it in `ProjectChecks`, `SetUpProjectCommandHandler` and `ChangeProjectCommandHandler`. Verify in `ProjectChecksTest` and `ProjectSetupTest` each scenario of the `project-setup` delta: allowing, raising and a lower share with and without `security`, turning off and a higher share without it, no reviewer, a version that does not fit, and a repository without named checks as a warning
- [ ] 1.4 Read and write it in the projects API, where a missing field keeps the setting. Verify in a slice test a request with it, without it and with `enabled: false`

## 2. The decision of governance

- [ ] 2.1 Write `AutomaticMergeSwitch` with its repository, `V10`, the use cases to stop, lift and read, and the events. Verify in handler tests who may do what, a second stop, a missing reason, and in a persistence test with PostgreSQL that of two simultaneous changes one is refused
- [ ] 2.2 Write `MergeSample` with its repository and table in `V10`, the drawing for an automatic merge and the decision. Verify in unit and persistence tests: shares of 1, 50 and 100 with a fixed source of numbers, the same merge twice, a merge by a person, the requester, a person without the role or the project, a defect without a description, and two decisions at once
- [ ] 2.3 Write `AutomaticMergeRule` (pure) and `AutomaticMerges.decide`, as in the table of decision 2. Verify with a unit test for each row alone and for all reasons together, among them tier 2 in a project that allows 1, a policy activated since that raises the tier, a tier that an agent raised, an approval required since, one given for another digest, a medium finding open and accepted, a verification that did not pass, no assessment, and that a switch that cannot be read fails the call
- [ ] 2.4 Add `MergeSamples.of(ids)` in one lookup. Verify in the persistence test the number of statements

## 3. What the platform says

- [ ] 3.1 Carry the checks that were seen in `BuildJudge.Judgement`. Verify in `BuildJudgeTest` that the judgements of today stay, and that a named check that is missing, skipped or cancelled can be told
- [ ] 3.2 Add `draft` to `PullRequestState`, and `SourceHost.merge` with `merge-method` in `config/repositories.yaml`. Verify in `GitHubSourceHostTest` the request with `sha` and method, each answer of the table in decision 5, that a request is sent once, and that no message holds the token; and in a startup test that an unknown method names the repository
- [ ] 3.3 Write `MergeReadiness` (pure) for decisions 3 and 4. Verify with unit tests: each named check missing, running, failed and repeated, no names, another head, a round that merged commits of people, earlier authors, each state of a review by people and by bots, a draft, and `dirty` and `unknown`

## 4. The merge

- [ ] 4.1 Store outlook and grounds in the change set with `V15`, and add `automatic` and the grounds to `PullRequestMerged`. Verify in a new `ChangeSetTest` and the persistence test that rows and events from before can be read
- [ ] 4.2 Merge at the end of `CheckPullRequestCommandHandler`. Verify in `CheckPullRequestTest`: allowed, held with reasons of both sides, waiting for a check, feedback that goes first, a paused work item, a moved head, a refusal that is asked again only after an hour or a change, no answer followed by a look that finds the merge, a person who was faster, a failure of governance, and that the grounds are stored before the request
- [ ] 4.3 Add an architecture rule that only this handler calls `SourceHost.merge`. Verify that a call from another class fails the test
- [ ] 4.4 Say in the description of a new pull request that it may be merged and how to prevent it. Verify in `PullRequestDescriptionTest` with and without the setting, and above the allowed tier
- [ ] 4.5 Draw samples from `PullRequestMerged` in the control plane, with `asf.automatic-merge.max-waiting-reviews`. Verify in a startup test that an impossible value names the setting, and in a test of the subscription that a repeat draws nothing
- [ ] 4.6 Add the endpoints of decision 12 with their rules in `SecurityConfiguration`. Verify in `FirstSliceTest` and `SeparationTest`, and in a slice test the answers 200, 400, 403, 404 and 409 and what a requester sees of the switch
- [ ] 4.7 Record merges, switch and samples in `AuditEvents` and show them in the provenance. Verify in `AuditEventsTest`, `AuditJournalTest` and `FindProvenanceTest` the scenarios of the `audit-trail` delta, and that no reason or description is in the journal
- [ ] 4.8 Let `FakeGitHub` merge, refuse a merge, and name who merged. Write `AutomaticMergeIT`: a change of documentation that is merged by itself, one of ordinary code that waits, a review that holds, the stop and its end, and a control plane that is killed between the request and its record. Verify that it passes on Docker or Podman and that its methods do not depend on each other
- [ ] 4.9 Describe setting, conditions, switch, samples, branch protection, a policy rule for tier 1 and the way back in the README, and correct what says that the factory never merges. Verify that `ReadmeChecksTest` passes and that no such sentence is left in the README, the `AGENTS.md` files and `project-structure-and-modules.md`

## 5. What the results mean

- [ ] 5.1 Store reviewed changes in agent execution with `V28`, for the role of the feedback stage. Verify in handler and persistence tests: `simple@2.0.0`, `tests@1.0.0`, a repeat, and a work item without a version for the role
- [ ] 5.2 Count defects in `AgentCanaries.figures` and show both numbers for each version. Verify in the persistence test a defect of the canary, one of another role, a work item that is blocked and has a defect, and in the test of `CanarySweep` that a canary falls back because of them
- [ ] 5.3 Add `NOT_REVIEWED` and `SAMPLE_DEFECT` to `DeliveryFigures`, `WorkOutcomes` and `CanaryComparison`. Verify in their tests each scenario of the `factory-reporting` delta, and that the list behind the figure has the same work items
- [ ] 5.4 Add samples to the pending decisions and the stop to `GET /overview`. Verify in `FindOverviewQueryHandlerTest` for a code owner, the requester, an operator and an auditor

## 6. Portal

- [ ] 6.1 Add types, queries and examples. Verify that `PortalExamplesTest` passes
- [ ] 6.2 Offer the setting in setup and page of a project, with its warnings. Verify with portal tests: allowing with and without `security`, a repository that cannot take part, keyboard and axe
- [ ] 6.3 Show the switch in the frame of every page, with stop and lifting through `Decide`. Verify with portal tests for an operator, a security approver, an auditor and a requester
- [ ] 6.4 Show outlook, reasons and who merged on the page of a work item. Verify with portal tests: off, waiting, held for several reasons, merged by the factory and by a person, and a reason that this portal does not know
- [ ] 6.5 Write the page of a sample and its entry in `NeedsYou`, and the figures with `notReviewed`. Verify with portal tests: no defect, a defect without a description, a decision made meanwhile, and the requester
- [ ] 6.6 Add a merge and its review to `PortalIT`. Verify with `scripts/verify.sh portal`

## 7. Integration

- [ ] 7.1 Update the root `AGENTS.md`, the "First slice" section of `docs/requirements/project-structure-and-modules.md` and the rows about merging in `docs/requirements/portal-screens.md`. Verify that no text still says that only people merge
- [ ] 7.2 Run `scripts/verify.sh all` and verify that it passes
- [ ] 7.3 **(owner)** Protect the base branch of a test repository on GitHub with a required review that the App may bypass and a required check that it may not. Let one change of documentation merge by itself. Verify that the App is named as the one who merged, that a pull request with a failing required check is refused also when the factory asks, what `mergeable_state` says in both cases, and write what differs into design.md
