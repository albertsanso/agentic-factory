# asf-issue-tracking-adapter-github

`GitHubIssueTracker` implements `IssueTracker` with a token of `issues: write` for one repository. Lists, posting and changing go over REST (ETags, so an unchanged list costs nothing); an issue and its comments are read over GraphQL, as only it says when a text was edited. An issue is read again only when its `updated_at` changed, except before work starts. Comments are written one per second at most. A missing permission is logged once per repository. A repository that is gone for the token, or a refused issue, becomes `TrackerRefused`; anything that may pass becomes `TrackerUnavailable`.

## Tests

`./mvnw test -pl asf-issue-tracking/asf-issue-tracking-adapter-github -am` (`GitHubIssueTrackerTest`, against a fake GitHub in the JVM).
