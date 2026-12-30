# asf-change-delivery-adapter-github

Implements the ports with the REST API of GitHub, a GitHub App and the Git command line.

## Contents

- `GitHubApp`: signs the JWT of the App (RS256, 9 minutes) and trades it for an installation token
- `GitHubSourceHost`: implements `SourceHost`; the repository, the pull request, closing and removing a branch, and what following it reads: the state (with `merged_by`), commits with their parents, reviews and their comments, comparisons of two commits and the pull requests of a commit, permissions, branch heads, merge bases, checks, statuses and the logs of Actions jobs
- `GitHubHttp`: the calls, an in-memory cache of ETags for GET, and the mapping of statuses to transient or permanent failures
- `GitWorkspace`: implements `Workspace`; clones shallowly, applies the patch, commits and force-pushes one branch for the first delivery; imports a branch as a change; and adds a round on top of it, merging what people pushed meanwhile and never forcing; and redoes the merge of a merge commit, to compare the two
- `MergedFile`: reads the conflicts of a file that Git merged
- `PemKeys`, `GitHubCredential`, `Redaction`, `TransientDeliveryException`

## Rules

- A patch stays bytes (`Patch`): the output of `git diff` is never decoded. Importing a branch keeps at most `asf.max-change-size` of it, reads the rest so that Git does not block, and refuses the branch.
- The installation token is limited to one repository with `contents` and `pull_requests` write and `checks`, `statuses` and `actions` read. An installation that did not accept the read permissions gets a token without them (422 is answered by a second request), and the reads that need them are left out, with one warning per repository.
- Deployments are read with a token of `deployments: read` alone (`deploymentCredential`), so that an installation without that right keeps everything else; the lists are one page of 100, the newest first, with their ETags, and a missing right is warned about once per repository.
- The log of a check is read from a signed address of another host without the credential. It reaches Git only through `GIT_CONFIG_*` environment variables, never in arguments, URLs or files, and `Redaction` removes it from every message.
- 5xx, 429 and rate-limit 403 are transient; 401, 403, 404 and 422 are `DeliveryRefused`.
- Force-push only `HEAD:refs/heads/asf/<id>`, and only for the first delivery; a round pushes without force, and a branch that moved makes the push transient, so that the round starts again from the branch. The temporary directory is always deleted.
- `redoMerge` needs Git 2.40 (`merge-tree --merge-base`). It fetches four commits without history, writes nothing to the platform, and treats content and paths as Latin-1, so that no byte is lost. Its conflict markers are 40 characters long, set in `.git/info/attributes`, which counts before the attributes of the repository.
- Git runs on the host, or in the image, of the control plane, which calls `requireGit` when it starts: no templates, hooks or system configuration.
- `postReview` sends the event `COMMENT` only. A 422 on a review with comments is `LinesRefused`, so that everything goes into the summary.
- The login of the App (`GET /app`, `<slug>[bot]`) tells its reviews apart.

## Dependencies

- Uses: `asf-change-delivery-core`, Jackson
- Used by: `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-change-delivery/asf-change-delivery-adapter-github -am` (`GitWorkspaceTest`, `GitWorkspaceRoundsTest`, `GitWorkspaceRedoMergeTest`, `GitHubSourceHostTest`). End to end against a fake GitHub: `PullRequestIT` (`asf-e2e-tests`).

## Builds

Reads workflow runs, runs failed jobs again with a token of `actions: write` alone, reads the commits since a commit and comments on commits.
