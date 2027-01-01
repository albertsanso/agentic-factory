# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- `SubmitIntentCommand` creates intent and work item in one transaction and gives them random IDs. It checks access to the project with `accessOf`, which an auditor has everywhere; that auditors submit nothing is a rule of `SecurityConfiguration`, so of HTTP. `Projects.maySubmit` knows it.
- `WorkItemApi` has no way to submit or to answer: both are only in `-rest-api`.
- `AnswerWorkItemCommand` answers whatever blocks the work at that moment.
- Nothing is reachable from GitHub. The control plane polls, and one replica at a time does it under a `Lease`.
- `GitHubApp` and `GitHubHttp` (JWT, installation tokens, ETags, rate limits, redaction) are in `asf-change-delivery-adapter-github` and throw exceptions of change delivery. A token is asked for with exactly the rights that a purpose needs, and a purpose whose right was not accepted gets none (`RERUN_PERMISSIONS`).
- Users have an optional `github` login. It keeps authors of commits from approving and finds who broke a branch. Two users may have the same one, which happens when a person has a second user to approve with; only `slack` is checked to be unique.
- `asf-channels` shows how to reach people outside: rows that a sweep brings in line with what is true now.
- `PullRequestDescription` puts words of agents in code and leaves the intent as it is, since a user of the factory wrote it.

What is said here about GitHub was read in its documentation on 2026-12-31. The REST answer about an issue does not say when its text was edited; `lastEditedAt` of GraphQL does. The documentation that was read says neither whether a change of the title counts there, nor whether the token of an App may ask. Task 1.1 tries both.

## Goals / Non-Goals

**Goals:**

- An issue is one more way in, under the rules of the API: no right, stage or gate differs.
- What the issue shows is computed from the present state, whatever was missed.
- The core knows issues, labels and comments, and not GitHub.

**Non-Goals:**

- A second tracker, or a mapping from trackers to several repositories. The issue is in the repository that it changes.
- Exactly the moment of an edit or a label. Everything is seen up to one poll late.
- Commands in comments, such as cancel or retry. The comment about the progress links to the portal, which has them.
- Reading images, attachments, links, sub-issues or fields of projects.

## Decisions

### 1. A context of its own, `asf-issue-tracking`

```
 GitHub                      asf-issue-tracking                        other contexts
                 poll   +-------------------------+   submit, answer
 issues, labels ------> | IssueIntakeSweep        | -----------------> IntentIntake (work management)
 comments               |   TrackedIssue          |
                        |     + TrackerComment    |   read what is true
 comments <------------ | IssueReportSweep        | <----------------- WorkItemApi, GateDecisions,
              post,edit +-------------------------+                    ChangeDeliveryApi, Projects
```

`TrackedIssue` (aggregate) is one label that was set, with the `TrackerComment`s made for it:

```
            +--> REFUSED (reason)                 nothing starts, said once
 label set -+
            +--> WAITING --room--> STARTED --work ended, last comments posted--> ENDED
                    |
                    +--label removed or issue closed--> WITHDRAWN
```

It has the ID of the label event on GitHub, repository, number, the account that set the label (login and numeric ID), when, and the work item. Two unique indexes hold the rules: one row per label event, and one per issue that is `WAITING` or `STARTED`.

*Alternatives:* the module `asf-work-management-adapter-jira` of the structure proposal: an adapter of work management would have to know pull requests and gates, and its state would lie in that schema. A part of `asf-channels`: its notices go to one person after a check of their access, and an issue has no single reader.

### 2. The App code moves to `asf-platform-github`

`GitHubApp`, `GitHubHttp`, `GitHubCredential`, `PemKeys` and `Redaction` become a module of the platform, with two neutral exceptions (refused, transient) that each adapter translates. It moves without changes of behaviour, before anything else is built. The tokens stay as narrow as they are: the one for issues has `issues: write` for one repository and nothing else, so an installation without that right delivers as before.

*Alternative:* one adapter using the other, which would tie issue tracking to change delivery and its `core`.

### 3. Polling: a list with ETags, details only where needed

Every `ASF_GITHUB_POLL_INTERVAL`, under a lease `issues`, for each repository with `issues`:

1. The list of open issues with the label (REST, all pages, 304 costs nothing). Entries that are pull requests are dropped.
2. For each issue that has no row for its latest label event: title, description, `lastEditedAt`, and the label and rename events (GraphQL, one request).
3. For each issue with an open question: the comments since that question, with author and `lastEditedAt`.

Labels that were set before the factory first looked at a repository start nothing. That moment is a row per repository and label; it is removed at a start at which the setting is gone, so switching issues off and on again does not start what piled up, while an outage loses nothing.

*Alternative:* webhooks, which need an open address and still a poll for what was missed.

### 4. Submitting and answering through `IntentIntake`

A new interface in `asf-work-management-api`, served by `-adapter-api` through the buses:

- `submit(IssueIntent)` returns the work item, or why not. It checks `maySubmit` and then what `POST /intents` checks. The ID of the intent and of the work item are made from the ID of the label event, so a repeat finds the work item that exists. The channel is `issue`.
- `similar(user, repository, text)` returns the IDs of similar open work (`FindSimilarWorkQuery`).
- `answer(workItem, user, question, text)` checks `maySubmit` for the project of the work item.

The access checks are inside, in use cases, so that the next caller cannot forget them. The refusals in the issue are texts of the factory. A person who is unknown and one without access get the same.

`Intent` gets an optional `IssueLink`: address, number, account that set the label, time (`V26`, nullable columns). `WorkItemView`, provenance, the description of the pull request and the portal read it there and need nothing of issue tracking. The new field of `WorkItemView` is nullable, as DBOS reads results of steps that an earlier release stored.

### 5. What the requester vouched for

The text counts as it was when the label was set. If `lastEditedAt` or a rename is later than the label, nothing starts and the issue asks to set the label again. This is checked when work starts, so also after waiting for room. Otherwise somebody who can edit an issue could change what another person started.

The author of an issue can hide text from the one who sets the label. `IssueText` (pure) removes HTML comments and invisible and bidirectional control characters. `IntentText.ofIssue` then writes the title as the first line and fences the description, as for campaigns. What was taken is shown on the work item, and with a specification stage nothing is written before the requester approved what the Analyst understood.

*Alternative:* taking the text of the moment of the poll, which nobody vouched for.

### 6. Answers are bound to a question

`WorkItem` computes the digest of its open question from stage, reason and the number of clarifications. A repeated retry that ends with the same question has the same digest; every answer changes it. `AnswerWorkItemCommand` gets it as an optional parameter and is refused under the lock of the work item if it is another one. `WorkItemView` shows it.

The comment with the question keeps this digest. All comments of the requester after it that the poll finds are the answer, in their order. They count only if

- the numeric ID of their author is that of the account that set the label, as logins can be given up and taken by others,
- the account still belongs to the same user in the users file, and
- `lastEditedAt` is empty, since whoever maintains a repository can edit the comments of others. For an edited one, the question asks for a new comment.

The comment says how it will be read: "Your next comment in this issue is the answer." Everything that blocks work can be answered this way, as in the portal, also a budget that is used up; the text of the factory then says that an operator is needed.

*Alternative:* a prefix such as `/answer`. It avoids taking a remark for an answer, but people forget it and then wait for nothing. A wrong answer costs a run and can be corrected at the next question or gate.

### 7. Comments follow from the state

`IssueReportSweep` runs every 15 seconds over the rows that are not finished. `IssueReport` (pure) computes from work item, open gate and pull request which comments there should be:

| Comment | When | Afterwards |
| --- | --- | --- |
| progress, one per row | the label was accepted, or refused | changed in place |
| question, one per digest | `BLOCKED` | "answered" or "closed" |
| specification, one per gate | an open gate about a specification | "decided" |
| pull request, one per row | it is open for the first time | stays |
| end, one per row | `CANCELLED`, or `DONE` without a merge | stays |

Changing a comment notifies nobody, a new one does. So only what somebody should see is new, and questions and specifications mention the requester. After a merge the progress comment changes, and GitHub closes the issue.

A comment is stored as `PENDING` first and has a marker, an HTML comment with its ID. Before a `PENDING` one is posted again, the comments of the App in that issue are searched for the marker. Changes are sent only if the digest of the text differs. Failures that may pass are repeated with growing delays up to 5 minutes; a refusal (deleted, locked, moved) ends the reports of this row and nothing else. Comments are sent one per second at most, as GitHub limits them.

`GateDecisions` gets `openGate(workItemId)`, as today a gate is found by its ID only.

*Alternative:* subscriptions to events. They save seconds, need a handler for each kind and miss what has no event, such as a gate that is withdrawn.

### 8. What a comment holds

`IssueCommentText` writes all of them. Only the question holds words that the factory did not write: at most 10,000 characters, in a fence longer than any run of backticks in it, under "Written by an agent". In a fence, GitHub makes no mention, reference or image. Stage, status and links are typed fields. Similar work is linked by ID, without its title, as a repository can have moved from another project. Neither costs nor findings are posted.

### 9. The pull request closes the issue

The description of the pull request begins with `Closes owner/name#12`, which GitHub follows if the base is the default branch. For this work the intent is put in a fence, as an outsider may have written it. Merging stays with people, who can take the line out.

### 10. Settings

```yaml
      my-service:
        github: acme/my-service
        issues:
          label: factory
          max-open: 5      # the default; blocked work does not count
```

The start stops, naming the setting, if `issues` is there without `github`, without a label, with a `max-open` below 1, without `ASF_PUBLIC_URL` and `ASF_PORTAL_DIR`, if two repositories have the same `github` and label, or if two users have the same `github` login, compared without case. The last one is checked only when a repository has `issues`, as the login then says who acts; existing users files stay valid without it. A user without `github` cannot start work from issues, and `identities.sh` needs no change.

The limit exists because GitHub sets a label on a whole page of issues with one click, and each starts work that costs money.

## Risks / Trade-offs

- [A person with two users wants to keep `github` on both, so that neither approves their own commits] → with `issues` only one can have it, and the README says to put it on the user that submits. That a commit of theirs then no longer keeps the second user from approving is the price, and the README names it.
- [A GitHub account is as good as an API token for starting work and answering] → only in repositories with `issues`, and never for a gate. Setting a label needs rights in the repository. The README says so.
- [A login in the users file was given up and somebody else took it] → they also need the right to set labels there; answers check the numeric ID.
- [The question of an agent quotes something that readers of the issue may not see, such as an answer of an external tool] → reports in pull requests have the same readers today. The README advises against `issues` on public repositories whose agents have external tools.
- [A remark of the requester below a question is taken as the answer] → the question says so, and what was taken is shown on the work item.
- [An outsider plants instructions in an issue] → hidden text is removed, the text is fenced, a person sets the label, and every check and gate stays.
- [The App may not ask GraphQL, or `lastEditedAt` leaves something out] → tried first (1.1). If it does not work, the change stops there and this design is revised, as decisions 5 and 6 rest on it.
- [Up to one interval, 2 minutes, until something happens] → as for reviews of pull requests.
- [Somebody with Slack hears of a question twice] → accepted.

## Migration Plan

A new schema `issue_tracking` with its own Flyway history, and nullable columns in `work_management`. No workflow step changes, so `dbos.application.version` stays. Add the permission to the App and accept it for each installation, then add `issues` to repositories. Going back: remove `issues` first; the previous release runs on the new schema, and work that has started goes on without reports in its issue.

## What was tried (task 1.1)

Tried on 2026-12-31 with a token of `issues: write` alone, on a private repository; the output is in `probe/issue-probe.log`, which Git ignores.

- The token may ask GraphQL.
- `lastEditedAt` of an issue is set by a change of its description, and **not** by a change of its title, which only a `RenamedTitleEvent` shows. So an edit is the later of the two, as decision 5 has it. Labels change neither.
- A labelled event has an ID, and its actor a login and a numeric ID.
- A comment has `lastEditedAt` and `editor`, also when somebody other than its author changed it. Decisions 5 and 6 hold.
- The App is `name` as an author in GraphQL and `name[bot]` over REST.
- **The App can comment on a locked issue** (HTTP 201). GitHub does not refuse it, so the adapter reads the issue before it posts or changes a comment, and takes a locked one as refused.
- An issue that does not exist gives an error of type not found over GraphQL, and 404 over REST.
- A transferred issue: GraphQL finds none under the old number, REST answers 301 to a read and 404 to a new comment.
- A deleted issue: GraphQL finds none, REST answers 410 to a read and 404 to a new comment. All of these are taken as refused.

## What was tried (task 6.5)

Tried on 2026-12-31 on the same private repository, with the shipped workflow and agents, the real App and the real model, looking at GitHub every 30 seconds. Claude ran it for the owner.

A vague request for a section in the README got the label. The Analyst asked for the language, the requester answered in the issue, the specification was approved, and pull request 7 changed `README.md` alone. Merging it closed issue 6 as completed. It took less than five minutes from the label to the merge and cost $0.38.

- The issue got four comments of the factory: progress, question, specification and pull request. The first three were changed in place, and none was posted twice.
- Nothing differed from decisions 3 to 9.
- The question begins with "Stage 'specify' failed:", as `blockedReason` does everywhere. In an issue it reads as if something broke, although the Analyst only asked.
- After the merge the progress comment still names the last stage, `security`.

Not tried here: the specification was approved over the API that the portal uses, and not on its page; the change was tier 0, so no gate about the change opened.
