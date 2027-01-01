# asf-issue-tracking-core

`TrackedIssue` is one setting of the label: `WAITING`, `STARTED`, `REFUSED`, `WITHDRAWN` or `ENDED`, with its `TrackerComment`s. Ports: `IssueTracker`, `TrackerAccounts`, `TrackedIssueRepository`.

## Rules

- Work starts only for a user of the factory, with the text as it was when the label was set, and up to `max-open` per repository; blocked work does not count.
- An answer is a comment of the account that set the label (its numeric ID), after the question, unedited, while the login is still that of the same user.
- `IssueReport` (pure) decides which comments there are, `IssueCommentText` writes every one. Words of agents are only in a question, in a fence, so that nothing in them acts. No costs, findings or titles of other work.
- A comment is stored as pending before it is posted, and found again by its marker. An unavailable tracker is tried again with growing delays up to 5 minutes; a refusal (deleted, locked, moved) ends the reports of that row and nothing else.

## Tests

`./mvnw test -pl asf-issue-tracking/asf-issue-tracking-core -am`, with a fake tracker and storage in memory (`World`).
