# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and registers new handlers in `BusConfiguration`. Each group leaves `scripts/verify.sh all` green and can be merged alone; nothing starts from an issue before group 5.

## 1. Try GitHub, and share its client

- [x] 1.1 **(owner)** Give the App *Issues: read and write* on a test repository. With a throwaway program and a token that has only `issues: write`, read an issue over GraphQL (`lastEditedAt` after a change of the description, of the title and of labels; label and rename events with their IDs and accounts; comments that their author and somebody else edited), post and change a comment, and read a transferred, a locked and a deleted issue. Verify by writing what differs into design.md; stop and revise it if edits cannot be seen
- [x] 1.2 Move the App, HTTP, key and redaction code to `asf-platform-github` with neutral exceptions, and translate them in `asf-change-delivery-adapter-github`. Verify that the tests of the adapter pass with no change but imports, and that `asf-architecture-tests` covers the new module
- [x] 1.3 Add a token with `issues: write` alone, and GraphQL to the client, with the address for GitHub Enterprise. Verify in the tests of the module: the rights asked for, 422 as "not accepted", errors inside an answer with status 200, rate limits, and no token in any message

## 2. Intake in work management

- [x] 2.1 Add `IssueLink` to `Intent` with `V26`, and to `WorkItemView`. Verify in a persistence test that it reads back, that rows from before have none, and that a stored `WorkItemView` without the field can be read
- [x] 2.2 Write `IssueText` and `IntentText.ofIssue`. Verify with unit tests: HTML comments (also unclosed and in a code block), invisible and bidirectional characters, fences in the text, an empty description, a title that begins with a fence
- [x] 2.3 Add the use case that submits an intent from an issue, and `IntentIntake.submit` and `similar`. Verify in handler tests: an unknown user, an auditor, no access, a project with required iterations, repositories that cannot be read, a repeat with the same label event, and that similar work of other projects is left out
- [x] 2.4 Compute the digest of the open question in `WorkItem`, show it in `WorkItemView`, and let `AnswerWorkItemCommand` refuse another one; add `IntentIntake.answer`. Verify in `WorkItemTest` and handler tests: the same question after a retry, another one after an answer, an answer that lost against one in the portal, lost access, and that `POST /work-items/{id}/answer` works as before
- [x] 2.5 Compare title and description of the issue in `OpenWorkListJdbc`, without the text of the factory around them. Verify in the slice test of similar work

## 3. What others show of the issue

- [x] 3.1 Name and close the issue in `PullRequestDescription`, with the intent in a fence for such work. Verify in its test each scenario of the `change-delivery` delta, and that descriptions of other work are unchanged
- [x] 3.2 Name issue, account and time in the provenance. Verify in the tests of provenance, and in `AuditJournalTest` that the text of an answer is not in the journal
- [x] 3.3 Add `GateDecisions.openGate(workItemId)`. Verify in handler tests: no gate, an open one about a specification and about a change, one that was withdrawn
- [x] 3.4 Show the issue in `GET /work-items/{id}` and on the page of a work item. Verify with `PortalExamplesTest` and a portal test with and without an issue, axe included

## 4. Issue tracking

- [x] 4.1 Create `asf-issue-tracking` with `-core`, `-persistence` and `-adapter-github`, in the parent POM, the Enforcer rule and the architecture tests, each with an `AGENTS.md`. Verify with `./mvnw test`
- [x] 4.2 Write `TrackedIssue` with `TrackerComment` and the ports `IssueTracker`, `TrackerAccounts` and `TrackedIssueRepository`. Verify in unit tests each transition of decision 1
- [x] 4.3 Write the schema `issue_tracking` and its repository, and add it to `PlatformConfiguration`. Verify with PostgreSQL: the same label event twice at once, a second row for an issue with open work, a new one after the end, and the removal of the first look of a repository without the setting
- [x] 4.4 Write the use case that looks at the issues of a repository: new labels, refusals, waiting, room, the check of edits at the start. Verify in handler tests with a fake tracker each scenario of the requirements about starting, text, one piece of open work and the limit
- [x] 4.5 Write the use case that takes answers. Verify in handler tests each scenario of "Questions are answered in the issue", and several comments at once, a login that belongs to another account now, and a comment of the App
- [x] 4.6 Write `IssueReport` and `IssueCommentText`. Verify with tables of states: each row of decision 7, both kinds of refusal, a question over the length limit, and mentions, references, images and backticks in a question
- [x] 4.7 Write the use case that brings comments in line: pending, marker, digests, delays, refusals. Verify in handler tests: a stop after posting, nothing sent without a change, an outage during which several states passed, and a deleted, locked and moved issue
- [x] 4.8 Implement `IssueTracker` for GitHub. Verify against a fake GitHub in the module: several pages, pull requests in the list, 304, the events of a label set twice, a missing right logged once per repository, and one comment per second

## 5. Control plane

- [x] 5.1 Read `issues` of `config/repositories.yaml` with the checks of decision 10, and describe it in the file. Verify in a startup test each mistake and that nothing is asked for without the setting
- [x] 5.2 Implement `TrackerAccounts` from `ApiUsers`, comparing logins without case, and refuse a login that two users share if a repository has `issues`. Verify in `ApiUsersTest` and a startup test, also that such a users file is accepted without `issues`
- [x] 5.3 Add `IssueIntakeSweep` under the lease `issues` and `IssueReportSweep` with `asf.issues.report-interval`, both on threads of their own. Verify in tests that a repository that fails does not stop the others, that a slow GitHub does not hold up the outbox relay, and that an impossible interval stops the start
- [x] 5.4 Add metrics for work started, refused and comments that failed. Verify in the test of `FactoryMetrics`
- [x] 5.5 Describe issues in the README: the permission, the setting, the login of users, what a GitHub account can do, what is posted and who reads it, the limit, how to start again and how to stop work, public repositories, and going back. Verify that `ReadmeChecksTest` passes

## 6. Integration

- [x] 6.1 Give `FakeGitHub` issues with labels, edits and comments, over REST and GraphQL. Write `IssueIT`: a label that leads to a merged pull request with the specification approved over the API, a question answered in the issue, a stranger who sets the label, an edit after the label, and more issues than the limit. Verify that it passes on Docker or Podman and that its methods do not depend on each other
- [x] 6.2 In it, stop the control plane between posting a comment and noting it, and let GitHub fail while the work moves on. Verify that no comment is there twice and that the issue shows the present state afterwards
- [x] 6.3 Update the root `AGENTS.md`, `asf-work-management/AGENTS.md` (Jira adapter) and `docs/requirements/project-structure-and-modules.md` (module tree and "First slice"). Verify that no text still says that work cannot start from an issue
- [x] 6.4 Run `scripts/verify.sh all` and `openspec validate sync-issue-trackers --strict`, and verify that both pass
- [x] 6.5 **(owner)** On a test repository, start work from an issue, answer a question there, approve the specification in the portal and merge. Verify that the issue is closed, and write what differs into design.md
