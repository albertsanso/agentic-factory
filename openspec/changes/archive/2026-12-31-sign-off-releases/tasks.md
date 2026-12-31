# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and registers new handlers in `BusConfiguration`. Each group leaves `scripts/verify.sh all` green and can be merged alone: signatures (groups 1 and 2) are useful without releases, and releases (3 to 7) without audit packs. Until group 9 no shipped workflow uses either, so tests bring their own definitions.

## 1. Signatures: settings and confirmation

- [x] 1.1 Add `signature` to gates and to `iterations` in `WorkflowDefinition`, `CompiledWorkflow`, `WorkflowFiles`, `WorkflowFileText`, drafts and storage, with a migration. Verify in `WorkflowFilesTest`, `WorkflowCatalogueTest` and `WorkflowPublicationTest` that no published version is seen as changed and each invalid form names file and setting, and in `WorkflowSerializationTest` that a stored workflow without the fields is still read
- [x] 1.2 Add `POST /signatures` to `asf-platform-portal` as in decision 6, with its table in the schema `portal`, the shared `SignInLimit` and its rule. Verify in tests with PostgreSQL and a fixed clock each scenario of the `service-authentication` delta, that two uses at once count once, that a bearer token is refused, and that no log line or answer holds the password
- [x] 1.3 Add `canSign` to `Person` and the two checks of decision 9 to `ProjectChecks`. Verify in `ProjectChecksTest` each scenario of "Signing roles have somebody who can sign", and that projects without signatures get the same answers as before

## 2. Signed gates and scopes

- [x] 2.1 Store with a gate whether it needs signatures, read from the workflow version of its work item when it opens, and with a decision whether it was signed and its meaning. Verify in `GateTest` and `FirstSliceTest` each scenario of the `human-gates` delta, with a role that only the policy adds, and that an approval with the token of an approver is refused; and that `dbos.application.version` needs no change
- [x] 2.2 Do the same for `Submission` of scopes and scope changes. Verify in `PlanningSliceTest` the scenarios of the `iteration-planning` delta
- [x] 2.3 Replace the approve button in Slack by a link for such gates, and refuse approvals from chat. Verify in `NoticeTextTest` and with `FakeSlack` both scenarios of "Signed approvals are not given in chat", and that requesting changes still works
- [x] 2.4 Ask for the password in `Decide.tsx` and `DecideScope.tsx`, and show signed decisions. Verify in `approvals.test.tsx` and `iterations.test.tsx` each scenario of "People sign in the portal", and in `PortalIT` one signed gate from the button to the record
- [x] 2.5 Edit signatures in the workflow editor and count a dropped one in `ControlDifference`. Verify in `ControlDifferenceTest` and `workflows.test.tsx` the scenarios of the `workflow-authoring` delta that concern signatures
- [x] 2.6 Record in `AuditEvents` and provenance whether an approval was signed. Verify in `AuditEventsTest` the scenario of "Signatures are recorded"
- [x] 2.7 Describe signatures in the README: what one means, who can sign, what it does not prove. Verify that `ReadmeChecksTest` passes

## 3. What a release holds

- [x] 3.1 Add the `release` block to definitions with the checks of decision 7, its roles to `ProjectChecks`, and its part of `ControlDifference` and the editor. Verify in `WorkflowFilesTest`, `ProjectChecksTest`, `ControlDifferenceTest` and `workflows.test.tsx` the scenarios of "Definitions can govern releases" and "Releases have approvers", and that the default project raises no warning about these roles
- [x] 3.2 Extend `SourceHost` with the comparison of two commits and the pull requests of a commit. Verify in `GitHubSourceHostTest` against the local HTTP stub: pages, a range that diverged, a commit without a pull request, the limit of decision 2, and a rate limit as transient
- [x] 3.3 Write `ReleaseContents` (pure): from first parents and known merges to work items and outside changes. Verify with unit tests merge commits, squash, rebase, direct pushes, people's commits on a branch of the factory, a merge that is not recorded yet and an empty range; and with `git` repositories made in the test that every commit of the range is accounted for
- [x] 3.4 Write the aggregate `Release` with states, statements and repository, and its migration in `change_delivery`. Verify with unit tests each transition of decision 3 and that repeats record nothing, and in a persistence test that two releases prepared at once store one
- [x] 3.5 Add `ReleaseTraces` to `asf-work-management-api`, one lookup for many work items. Verify in `PlanningSliceTest` with requirements, iterations, urgent work and work without either
- [x] 3.6 Write the use cases to prepare, read, change and cancel a release, with `ReadReleaseCommand` outside any workflow, and their endpoints and rules. Verify in handler tests each scenario of "Releases collect merged work" and "Everything between two releases is accounted for", in `FirstSliceTest` each role, and in `SeparationTest` that every operation is covered

## 4. Holding and signing off

- [x] 4.1 Write `ReleaseReadiness` (pure) with the points of decision 4, and statements. Verify with unit tests each scenario of "Incomplete releases are held", a flaky build, and a statement that covers several changes
- [x] 4.2 Write submitting, approving, refusing and taking back, with the digest and with signatures where the definition asks for them, and `GET /release-approvals`. Verify in handler tests each scenario of "Releases need their sign-off", another person per role, an outdated digest, two last signatures at once, and that each part of decision 5 changes the digest
- [x] 4.3 Record the events in `AuditEvents`, and add release and deployment to provenance. Verify in `AuditEventsTest` and `AuditJournalTest` the scenarios of "Releases are recorded", and that no text of a person or agent is in the journal
- [x] 4.4 Add the notice for releases to channels, with reminders. Verify in `NoticeKeeperTest` and `NoticeTextTest` the scenarios of "Approvers are told about releases"

## 5. Tags

- [x] 5.1 **(owner)** On a test repository, create an annotated tag with the token of the App on a commit of the base branch, once also on one that changes a file below `.github/workflows`. Verify that a workflow that listens for tags starts, and write what differs from decision 10 into design.md before 5.2
- [x] 5.2 Read `releases.tag-prefix` and `releases.production` into `DeliveryTarget`, and create tags on `ReleaseSigned`. Verify in `DeliveryTargetsTest` unknown keys and invalid prefixes, in `GitHubSourceHostTest` a tag that exists at the same and at another commit and a refusal, and in handler tests each scenario of "Signed releases are tagged"
- [x] 5.3 Teach `FakeGitHub` comparisons, tags and deployments, and add `ReleaseIT` with a definition of the test: two merged work items and a pull request of a person become a release that waits for its statement, is approved by two people and tagged. Verify that work merged meanwhile is in the next release
- [x] 5.4 Add to `RecoveryIT` a kill of the control plane between two tags. Verify that each repository has one tag on the signed commit

## 6. Deployments

- [x] 6.1 Add a credential that can only read deployments, and read them. Verify in `GitHubSourceHostTest` the permissions of each token that is asked for, that a missing one is logged once and leaves the reading of checks alone, and that unchanged answers use the ETag
- [x] 6.2 Write `Deployment`, its table, `DeploymentPoller` under a `Lease` and the endpoint that reports one. Verify in handler tests on a fixed clock each scenario of "Deployments are recorded", and that a failing repository does not hold up the others
- [x] 6.3 Store deployments for work items on `ReleaseDeployed`, with `RequirementStatus.DEPLOYED`. Verify in `BacklogTest` each scenario of the `requirements-management` delta, and that a repeated event changes nothing
- [x] 6.4 Add the figure for time to production, and releases to the pending decisions. Verify in `DeliveryFiguresTest` and `FindOverviewQueryHandlerTest` the scenarios of the `factory-reporting` delta
- [x] 6.5 Extend `ReleaseIT` with a deployment to production, a rollback and one from before the sign-off. Verify what the work items and the release show

## 7. Release notes and portal

- [x] 7.1 Ship `config/artifact-types/release-notes/1.0.0.json` and `config/agents/release-writer/1.0.0`, and take the result in `FinishRunCommandHandler`. Verify in `ArtifactTypeFilesTest`, `AgentFilesTest`, `AgentTest` and the tests of that handler that a malformed result fails the run, and in handler tests of both contexts that `ProposalEnded` of one kind leaves the other alone
- [x] 7.2 Write the list of changes, requesting a draft and taking it. Verify in handler tests each scenario of "Release notes are drafted and edited", an unknown work item in a draft included, and with a title that holds fences and addresses the agent
- [x] 7.3 Build the pages of releases, their part in approvals, dashboard and work items. Verify in `releases.test.tsx`, with examples that `PortalExamplesTest` compares, each scenario of the `web-portal` delta about releases, and in `PortalIT` a release from its preparation to its signature
- [x] 7.4 Describe releases in the README: preparing, what holds one, statements, tags, how to deploy on tags only, deployments with their permission, and reporting one from a pipeline. Verify that `ReadmeChecksTest` passes

## 8. Audit packs

- [x] 8.1 Add `ProvenanceRecords` to `asf-governance-api`. Verify in `FirstSliceTest` that it gives what `GET /work-items/{id}/provenance` gives
- [x] 8.2 Write `AuditPackComposer` and store its files in a table that refuses changes, with the hash of the manifest in the digest and the sign-off added by the last signature. Verify with unit tests the files of decision 14 and that no conversation, argument or prompt is in them, and in a persistence test that `UPDATE`, `DELETE` and `TRUNCATE` fail
- [x] 8.3 Serve the pack as a ZIP. Verify in `FirstSliceTest` that two downloads are the same bytes, that each hash of the manifest is right, and each role; and in `ReleaseIT` that an untraced change holds the sign-off
- [x] 8.4 Measure a pack of 100 work items with 10 runs each. Verify that submitting it takes less than a minute and downloading it does not load it into memory as a whole, and note its size in the README
- [x] 8.5 Describe the pack in the README: files, how to check the hashes with standard tools, backups. Verify that `ReadmeChecksTest` passes

## 9. The templates

- [x] 9.1 Ship `config/workflows/standard-1.2.0.yaml` and `regulated-1.0.0.yaml`. Verify in `WorkflowFilesTest` that 1.2.0 differs from 1.1.0 only in `release`, in `WorkflowWalkTest` that no way through `regulated` delivers without a signed approval, and in startup tests that an upgrade changes no project
- [x] 9.2 Verify in a new `RegulatedIT` with real sandboxes the whole way: a requirement, a signed scope, a signed specification, tasks, a signed change of tier 0, merge, a release with two signatures, its pack and its deployment
- [x] 9.3 Extend `UpgradeIT`: work that is open at a gate before the upgrade is approved afterwards without a signature
- [x] 9.4 Describe the template in the README, and settle the open rows of `docs/requirements/portal-screens.md`. Update "First slice" in `docs/requirements/project-structure-and-modules.md` and the root `AGENTS.md`. Verify that `ReadmeChecksTest` passes, and that every key and endpoint named exists

## 10. Final check

- [x] 10.1 Try the way back of the design once by hand on a Compose installation: a project with a finished release, then the release from before this change. Verify that it starts and finishes an intent, and that the README names what it cannot show
- [x] 10.2 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass
- [ ] 10.3 **(owner)** Make one release of a real repository with real Claude, which is billed, whose pipeline deploys on the tag. Verify that the notes are usable, that the deployment is recorded, and that somebody who did not build this finds the answer to "who approved this change, and which tests cover it" in the pack
  - Run on 2026-12-31 on `albertsanso/demo-app-1-repository` with real Claude: release `v1.0` was signed, tagged and deployed, the deployment was read from GitHub, the drafted notes were used unedited, and the pack named the approvers and the tests of each criterion. Drafting notes failed first (`maxItems` in the output schema), which is fixed. Still open: somebody who did not build this has to find those answers in the pack.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
