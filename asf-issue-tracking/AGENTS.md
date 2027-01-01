# asf-issue-tracking

Bounded context that starts work from labelled issues of a tracker and keeps each issue told what becomes of it. Runs inside the control plane. The core knows issues, labels and comments, and not GitHub.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-issue-tracking-core](asf-issue-tracking-core/AGENTS.md) | `TrackedIssue`, the use cases, the report and the text of its comments. |
| [asf-issue-tracking-persistence](asf-issue-tracking-persistence/AGENTS.md) | The schema `issue_tracking`. |
| [asf-issue-tracking-adapter-github](asf-issue-tracking-adapter-github/AGENTS.md) | GitHub issues. |

## How it fits together

`IssueIntakeSweep` of the control plane, under the lease `issues`, pushes `LookAtIssuesCommand` and `TakeAnswersCommand` for each repository with `issues`; `IssueReportSweep` pushes `ReportIssueCommand` for each unfinished row. Work management is reached through `IntentIntake` and `WorkItemApi`, governance through `GateDecisions`, delivery through `ChangeDeliveryApi`. It publishes no events: what an issue shows is computed from the present state.

An issue is one more way in, under the rules of the API: no right, stage or gate differs, and nothing is approved by a comment.
