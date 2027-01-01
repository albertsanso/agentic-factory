# asf-issue-tracking-persistence

Plain JDBC in the schema `issue_tracking`: `tracked_issue`, its `tracker_comment`s and `first_look`. Two keys hold the rules: one row per label, and one `WAITING` or `STARTED` row per issue. Tested with PostgreSQL by `IssueTrackingPersistenceTest` of the control plane.
