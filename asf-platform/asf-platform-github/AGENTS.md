# asf-platform-github

The GitHub App and the calls to GitHub, for the adapters that talk to it: change delivery and issue tracking. It knows no domain concept.

## Contents

- `GitHubApp`: signs the JWT of the App (RS256, 9 minutes) and trades it for an installation token of one repository, with exactly the rights asked for; `issueToken` has `issues: write` alone
- `GitHubHttp`: REST calls with an in-memory cache of ETags, GraphQL (its address for GitHub Enterprise Server follows from that of the REST API), and what failures mean
- `GitHubRefused` (with the status) and `GitHubUnavailable`: repeating cannot help, or may
- `InstallationToken`, `PemKeys`, `Redaction`

## Rules

- A token never appears in a message or in `toString`: every message passes through `Redaction`.
- 5xx, 408, 429 and rate limits are unavailable; everything else is refused. Errors inside a GraphQL answer with status 200 mean the same.
- A right is asked for only where it is used, so that an installation that did not accept it keeps everything else.
- Each adapter translates the two exceptions into its own.

## Tests

`./mvnw test -pl asf-platform/asf-platform-github -am`, against a fake GitHub in the JVM.
