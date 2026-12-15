# asf-change-delivery-adapter-github

Implements the ports with the REST API of GitHub, a GitHub App and the Git command line.

## Contents

- `GitHubApp`: signs the JWT of the App (RS256, 9 minutes) and trades it for an installation token
- `GitHubSourceHost`: implements `SourceHost`; the repository, the pull request, closing and removing a branch
- `GitHubHttp`: the calls, and the mapping of statuses to transient or permanent failures
- `GitWorkspace`: implements `Workspace`; clones shallowly, applies the patch, commits and force-pushes one branch
- `PemKeys`, `GitHubCredential`, `Redaction`, `TransientDeliveryException`

## Rules

- The installation token is limited to one repository with `contents` and `pull_requests` write. It reaches Git only through `GIT_CONFIG_*` environment variables, never in arguments, URLs or files, and `Redaction` removes it from every message.
- 5xx, 429 and rate-limit 403 are transient; 401, 403, 404 and 422 are `DeliveryRefused`.
- Force-push only `HEAD:refs/heads/asf/<id>`. The temporary directory is always deleted.
- Git runs on the host of the control plane: no templates, hooks or system configuration.

## Dependencies

- Uses: `asf-change-delivery-core`, Jackson
- Used by: `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-change-delivery/asf-change-delivery-adapter-github -am` (`GitWorkspaceTest`, `GitHubSourceHostTest`). End to end against a fake GitHub: `PullRequestIT` (`asf-e2e-tests`).
