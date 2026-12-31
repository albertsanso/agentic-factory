# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and registers new handlers in `BusConfiguration`. Each group leaves `scripts/verify.sh all` green and can be merged alone; without group 3 no work item has a brief.

## 1. Searching a repository

- [x] 1.1 Add `asf-scan find <criterion>` with the document `asf-find/1` of decision 6, for advisory (with aliases), dependency and text. Verify in `OutputsTest` and a new `FindTest`: each criterion with and without a match, a dependency only in its target version, a version from a parent, unreadable build files, a text that starts with `-` or holds quotes and pattern characters, a link that leads out of the checkout, more than 50 matches, and that no line of a file is in the document
- [x] 1.2 Add `RepositorySearch` to `asf-quality-api` and its implementation beside `ScanCheck`, with the same cleanup of sandboxes. Verify in a unit test with a fake `SandboxApi`: a match, no match, unreadable files as unknown, no scanner image, exit code 2 of an older image, a timeout, truncated output, execution unavailable, and that the sandbox is removed each time
- [x] 1.3 Extend `ScannerIT` with a search for a known advisory and a dependency in the real image, and describe in the README that the image must be built again. Verify with the profile `scanner`

## 2. The brief as a specification

- [x] 2.1 Add the campaign link, `fromBrief` and `WorkItemApi.brief` to work management, with the columns of `V24` and nothing that sets them yet. Verify in `WorkItemTest` and a persistence test that they read back as stored and that rows from before have neither
- [x] 2.2 Let `Trigger.Started` carry `fromBrief`, read in a step of `started`, and raise `dbos.application.version`. Verify in `WorkflowInterpreterTest` for `simple@2.0.0`, `planned@1.0.0` and `simple@1.2.0`, in `DeliveryWorkflowTest` that a repeat decides the same, and that `WorkflowWalkTest` passes unchanged
- [x] 2.3 Answer with the brief as version 1 in `Specifications` of agent execution, with neither run nor stage. Change `DeliveryWorkflow` (which compares the stage), `StageResultsAdapter`, `OpenGateCommandHandler`, `FindWorkItemSpecificationsQueryHandler`, `SpecificationController` and `ProvenanceComposer` where they need the run. Verify with a test for each: instructions of a Coder as approved, `PlanRules`, coverage from a Tester, the gate after the last stage being about the change, approver and time of the brief, the pull request, and a release that lists its criteria
- [x] 2.4 Let `FinishRunCommandHandler` require the criteria of the brief from a specification of a work item of a campaign without `fromBrief`. Verify in its test a specification that lacks one, one with a further one, and work without a campaign

## 3. Campaigns

- [x] 3.1 Write the aggregate `Campaign` with brief, criterion, limits, targets, pilot, revision and its events, as in decisions 1 and 7. Verify in `CampaignTest` each transition and each refusal of the spec, among them changes after the start, an old revision, no criterion, no pilot, leaving out the last of the pilot, and resuming with a used up budget
- [x] 3.2 Write `CampaignProgress` (pure). Verify with unit tests on tables of states: pilot unfinished, blocked, failed and passed; the limit reached exactly and exceeded; excused failures; a blocked target that goes on; limits per project over two campaigns and in all; blocked work with and without an open pull request; cost known only in part; every target ended
- [x] 3.3 Add the tables with `V25` and the repository in `persistence.campaign`, with the lock for all campaigns and `Isolation.REPEATABLE_READ` for reading. Verify in a persistence test with PostgreSQL that two sweeps at once start each target once
- [x] 3.4 Write `BriefRule` and `AdvanceCampaignsCommand` with the text of the intent in `IntentText`. Verify in handler tests: work after the specification stage, a risk class and a signature that demand a specification, a workflow without one, a project that requires iterations, a repository that is gone or no longer delivers, a repeat, and text with fences in instructions and matches
- [x] 3.5 Write the use cases of people: create, change, choose targets, search again, start, stop, resume, end with and without cancelling, leave out, find one and find all. Verify in handler tests each scenario of the spec that they answer
- [x] 3.6 Write the claiming of searches and the storing of their answers. Verify in handler tests: a lost claim, the last attempt, an answer for an earlier criterion, and that the others go on after a failure
- [x] 3.7 Compare title and instructions of a campaign in `OpenWorkListJdbc`. Verify in the slice test of similar work that an intent for the same finds the work of a campaign, and one that shares only words of the factory does not

## 4. Control plane

- [x] 4.1 Add `CampaignSweep` and `CampaignSearchSweep` with `asf.campaigns.*` (intervals, parallelism, default limits). Verify in a startup test that an impossible value stops the start and names the setting
- [x] 4.2 Add the endpoints of decision 9 with their rules in `SecurityConfiguration`, and `campaign` in the answers about work items. Verify in `FirstSliceTest` (`ALLOWED`) and `SeparationTest`, and in a slice test the answers 201, 400, 403, 404 and 409, and that a requester sees the title on a work item and nothing of other repositories
- [x] 4.3 Record the events in `AuditEvents`, and name the campaign in the provenance. Verify in `AuditEventsTest` and `AuditJournalTest` the scenarios of the `audit-trail` delta, and that no text of a brief or reason is in the journal
- [x] 4.4 Add running and stopped campaigns to `GET /overview` for operators and auditors. Verify in `FindOverviewQueryHandlerTest` the counts, and that a requester gets none
- [x] 4.5 Describe campaigns, their endpoints and settings in the README. Verify that `ReadmeChecksTest` passes

## 5. Portal

- [x] 5.1 Add types, queries and examples for campaigns. Verify that `PortalExamplesTest` passes
- [x] 5.2 Write the list and the form (brief, criterion, limits), the search with its results and the choice of repositories and pilot, and the start with what it names. Verify with portal tests: an unknown repository chosen by hand, one that cannot be chosen, marked specifications, a revision that changed meanwhile, a search that is still running, keyboard and axe
- [x] 5.3 Write the page of a started campaign with its actions through `Decide`, the entry in the navigation for those who may read it, the campaign on the page of a work item and the brief as its specification. Verify with portal tests: order by need, a stopped campaign with its cause, an auditor without actions, and a requester without entry or link
- [x] 5.4 Show campaigns on the dashboard, and stopped ones in `NeedsYou`. Verify with portal tests for an operator, an auditor and a requester

## 6. Integration

- [x] 6.1 Give `Factory` several repositories on `FakeGitHub` in two projects, and the stub of the scanner image a search. Write `CampaignIT`: search, choice, a pilot that is merged, the others within the limit of a project, one that is blocked, the end, and a campaign that stops after its pilot and touches nothing more. Verify that it passes on Docker or Podman and that its methods do not depend on each other
- [x] 6.2 Add a campaign to `PortalIT`, from the form to its page. Verify with `scripts/verify.sh portal`
- [x] 6.3 Update the root `AGENTS.md`, the "First slice" section of `docs/requirements/project-structure-and-modules.md` and the rows about campaigns in `docs/requirements/portal-screens.md`. Verify that no text still says that campaigns are missing
- [x] 6.4 Run `scripts/verify.sh all` and verify that it passes
- [x] 6.5 **(owner)** Build the scanner image and run a campaign for one dependency over two test repositories on GitHub. Verify that the search finds what is there, that the second one waits for the merge of the first, and write what differs into design.md
