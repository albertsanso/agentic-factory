# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- Each event starts a short workflow that performs one transition and ends. Waiting for something slow, such as a run or a gate, means: record that the work item waits, let another context do the work, and continue on the event that it records.
- A work item waits for one run, and every transition names the run whose outcome caused it (`after`). Late and repeated events are ignored by that check.
- The collected change of a work item is one patch against its base commit, made with `--no-renames` and `--binary`, and identified by `CodeChange.digest()`. `FindChangesQuery` returns the latest one; runs are never deleted.
- Only the execution process reads `config/repositories.yaml` (`asf.sandbox.repositories`, with `url` and `image`). It clones on the host from `url` and removes the remote, because the URL can hold credentials.
- The interpreter answers `Action.Complete` after the last stage and, where it has one, its approved gate. `DeliveryWorkflow` then calls `WorkItemApi.complete`.
- Subscriptions run inside the control plane. A handler that throws is retried with growing delays and set aside after 20 attempts.
- `StageResults` in agent execution's `api` returns the changes and the latest report of each stage. Governance stores the tier with its reasons and the decisions of each gate, but its `api` (`GateApi`) only assesses, opens and withdraws.

## Goals / Non-Goals

**Goals:**

- One branch and one pull request per work item, whatever repeats or crashes.
- The pushed commit holds exactly the change that the gate approved, on the commit that the agents started from.
- Write credentials live only in the control plane, last at most an hour, cover one repository, and leave no trace on disk or in logs.
- Repositories without pull requests, and every existing test, behave as today.

**Non-Goals:**

- Anything that happens after the pull request opens: CI results, review comments, conflicts, merges and closings. They come with `follow-pull-requests`, which also refuses approvals by authors of commits.
- Platforms other than GitHub, and GitHub Enterprise beyond configurable URLs.
- Credentials for cloning. The execution process clones from `url` as today; a private repository still needs a URL that it can read.
- Webhooks, and so the public endpoint and its secret, which `follow-pull-requests` needs first.

## Decisions

### A new context, `asf-change-delivery`, in the control plane

As in the target structure, with the modules that this change needs:

| Module | Contents |
| --- | --- |
| `asf-change-delivery-api` | `ChangeDeliveryApi` (`delivers(repository)`, `withdraw(workItemId)`, `find(workItemId)`), `PullRequestView`, the events `PullRequestOpened` and `DeliveryFailed` |
| `asf-change-delivery-core` | Aggregate `ChangeSet`; ports `SourceHost` (credentials, branch, pull request) and `Workspace` (commit and push); the description of the pull request; command, query and handler pairs |
| `asf-change-delivery-persistence` | Schema `change_delivery`, `V1` |
| `asf-change-delivery-adapter-api` | In-process `ChangeDeliveryApi` for the orchestrator |
| `asf-change-delivery-rest-api` | `GET /work-items/{id}/pull-request` |
| `asf-change-delivery-adapter-github` | GitHub App, REST calls and Git on the host |

The core uses the `api` of work management (description, requester, status), agent execution (`StageResults`: changes, reports) and governance. For governance, a new read-only interface `GateRecords` in `asf-governance-api` returns the latest assessment and the decided gates of a work item, served by `asf-governance-adapter-api`.

Alternatives:

- **A sixth process holding the credentials.** It would isolate them as the LLM gateway isolates model keys, but the control plane is already the trusted process and holds the database. The owner chose the control plane.
- **Push from the execution process.** It clones already, but the process that controls the sandboxes would also hold write credentials.

### Delivery is a wait like a run

When the interpreter answers `Complete` and the repository delivers, `DeliveryWorkflow` does not complete the work item:

1. `delivers` is read in a step, so that a repeated workflow decides the same.
2. `awaitDelivery(workItem, run)` sets the new status `DELIVERING` and records `DeliveryRequested(workItemId, runId)`. It returns false, and records nothing, if the work item no longer waits for `run` or is cancelled.

Change delivery subscribes to `DeliveryRequested`, does the slow work outside any workflow, and records `PullRequestOpened(workItemId, runId, number, url)` or `DeliveryFailed(workItemId, runId, reason)`. Two new workflows, `delivered` and `deliveryFailed`, call `complete(workItem, run)` or `block(workItem, run, reason)`. The existing check against `after` makes late and repeated events harmless.

If the repository does not deliver, the workflow completes the work item as today. A change of configuration takes effect on the next work item that reaches the end, not on one already `DELIVERING`.

`dbos.application.version` becomes `"5"`.

Alternative: **push and open the pull request in a step of `DeliveryWorkflow`.** It is simpler, but a GitHub outage would exhaust the step's attempts and fail the workflow. The outbox, in contrast, retries for hours with growing delays and keeps failed events for replay.

### The work item

`WorkItemStatus` gets `DELIVERING`. In that status:

- `cancel` works and records `WorkItemCancelled` as usual. The `cancelled` workflow also calls `ChangeDeliveryApi.withdraw`.
- `pause` is refused with 409: no stage is left to hold back.
- `answer` and `retry` are refused, as they are for everything that is not blocked.

A work item remembers that it was blocked while delivering. `retry` then sets `DELIVERING` again and records a new `DeliveryRequested` for the same run, instead of requesting a stage. `answer` is refused there, because no agent would read it. `WorkItemView` gets `delivering`, so that a person can tell what a retry does.

### `ChangeSet`, one per work item

| Field | |
| --- | --- |
| `workItemId` | Unique: the guarantee of one pull request |
| `runId`, `repository`, `baseCommit`, `digest` | What is delivered |
| `branch` | `asf/<work item ID>` |
| `commit` | ID of the pushed commit |
| `number`, `url` | The pull request |
| `status` | `REQUESTED`, `OPEN`, `FAILED`, `WITHDRAWN`, `EMPTY` |
| `createdAt` | Also the date of the commit |

Handling `DeliveryRequested`:

1. Load or create the `ChangeSet`, in a transaction with the row locked. If it is `OPEN` or `EMPTY`, record the outcome again and stop; if `WITHDRAWN`, stop.
2. If the work item is cancelled, withdraw and stop.
3. If the patch is empty, set `EMPTY` and record `PullRequestOpened` without a number. The work item becomes `DONE` and shows that nothing changed.
4. Push and open the pull request, as described below.
5. In a second transaction, set `OPEN` with number and URL, and record `PullRequestOpened`. If a cancel came in between (`WITHDRAWN`), close the pull request and delete the branch instead.

A failure that a repetition cannot fix sets `FAILED` and records `DeliveryFailed` with the reason: the App is not installed or lacks a permission, the repository or base commit does not exist on GitHub, the patch does not apply, or GitHub refuses the push or the pull request. Everything else throws, so the outbox retries it: time-outs, 5xx answers and rate limits. A retry by a person sets `REQUESTED` again.

The rule for deciding whether a failure is permanent belongs to the adapter. It throws `DeliveryRefused` for permanent failures and any other exception for transient ones.

### Exactly one pull request

Every step is repeatable on its own:

- **The commit is deterministic.** The author and committer are the App's bot account, the date is `createdAt`, and the message is fixed by the work item. Pushing again pushes the same commit ID.
- **The push is forced, but only to `refs/heads/asf/<id>`.** The refspec is built from the work item ID and nothing else. A branch left by a crash, or one that someone moved, is set back to the approved commit before a pull request exists.
- **Opening looks first.** `GET /repos/{owner}/{repo}/pulls?head={owner}:asf/<id>&state=all` adopts a pull request left by a crash instead of creating a second one. A closed one is adopted as it is and reported in the view; reopening it is up to people.

### The commit is built from the approved patch

`GitWorkspace`, in the adapter, works in a fresh temporary directory, which is always deleted afterwards:

```
git init
git fetch --depth=1 <github url> <base commit>      # fails if GitHub does not have it
git checkout --detach FETCH_HEAD
git apply --index --binary <patch>
git commit                                           # fixed author, date and message
git push --force <github url> HEAD:refs/heads/asf/<id>
```

The patch comes from agent execution, and the digest is computed again and compared with that of the `ChangeSet` (and so with the approved gate). A difference is a `DeliveryRefused`. `git apply` refuses paths outside the tree, and the commit carries the modes and symbolic links of the patch. Hooks do not run, because the repository is new and has no templates (`--template=`).

The URL is `<ASF_GITHUB_URL>/<owner>/<repo>.git`, built from configuration and never from the patch or the agents.

Alternative: **create blobs, trees and the commit through GitHub's Git Data API.** GitHub would sign the commits, but the tree would have to be built from the patch in Java, with modes, links and binary files, which `git apply` already does correctly.

### Credentials from a GitHub App

The control plane holds the App ID (`ASF_GITHUB_APP_ID`) and its private key (`ASF_GITHUB_APP_KEY_FILE`, PEM). For each delivery, the adapter:

1. signs a JWT of 9 minutes with RS256, using the JDK only;
2. finds the installation with `GET /repos/{owner}/{repo}/installation`;
3. creates an installation token with `POST /app/installations/{id}/access_tokens`, limited to that one repository and to `contents: write` and `pull_requests: write`. GitHub lets it expire after one hour.

The token lives in memory for one delivery and is not cached:

- **Git** receives it through `GIT_CONFIG_COUNT`, `GIT_CONFIG_KEY_0` and `GIT_CONFIG_VALUE_0` as `http.extraHeader`, never in arguments, URLs or `.git/config`, so `ps` and the files of the workspace do not show it. `credential.helper` is emptied and `GIT_TERMINAL_PROMPT=0` is set.
- **Logs** never get Git's error output unfiltered: the adapter removes the token from it. Error messages that reach a work item are written by the adapter, not copied from Git or GitHub.
- **Sandboxes and prompts** cannot get it, because nothing passes it to the execution process, the tool gateway or agent execution.

The control plane does not start if a repository has `github` but the App ID or key is missing or unreadable. The README tells operators to create the App with exactly these permissions, to install it only on the listed repositories, and to protect the default branch.

Alternative: **a fine-grained personal token.** It is easier to set up, but it lives for months and acts as a person.

### Configuration: `github` in `config/repositories.yaml`

```yaml
asf:
  sandbox:
    repositories:
      my-service:
        url: https://github.com/acme/my-service.git
        github: acme/my-service      # optional; without it, work ends with the patch
        base: main                   # optional; the default branch of the repository otherwise
```

The control plane now imports the same file, through `ASF_REPOSITORIES_FILE`, and reads only `github` and `base`. The execution process ignores both. Keeping one file means a repository is named in one place. The key stays under `asf.sandbox` so that existing files keep working.

The base commit must exist on GitHub. If `url` points to a mirror that is ahead of GitHub, delivery fails with that reason.

`ASF_GITHUB_API_URL` (default `https://api.github.com`) and `ASF_GITHUB_URL` (default `https://github.com`) allow GitHub Enterprise Server and the fake in the tests.

### The pull request

- **Title:** the first line of the intent, at most 72 characters.
- **Body**, in this order:
  - the intent;
  - the tier with its reasons;
  - the gate decisions, each with role, approver, time and digest;
  - the latest report of each stage, under the agent role and marked as written by an agent;
  - the work item ID, and a link if `ASF_PUBLIC_URL` is set.
- **Base:** `base`, or the default branch from `GET /repos/{owner}/{repo}`.
- Ready for review, not a draft: people already approved where the tier required it.

Agent text is untrusted and GitHub acts on some of it. In reports, `@name` and `#123` are put in code spans, and so are closing keywords such as `Fixes #12`. As a result, an agent can neither notify people nor close issues on merge. The body is cut at GitHub's limit of 65,536 characters, with a note. The commit message is the title and the trailer `ASF-Work-Item: <id>`, without agent text.

### API

| Call | Answer |
| --- | --- |
| `GET /work-items/{id}/pull-request` | `status`, `number`, `url`, `branch`, `commit`, `reason`; 404 before delivery is requested |

It is open to requesters and operators, like the other reads of a work item, and to no service.

### Tests use a fake GitHub

`asf-e2e-tests` gets `FakeGitHub`, as `FakeClaude` stands in for Claude. It is an HTTP server that:

- serves Git over HTTP through `git http-backend`, pushing to bare repositories in `target/`;
- answers the REST calls above;
- issues tokens for the key it was given, checks them on every call and push, refuses a token for another repository or after its expiry, and records every request.

The execution process clones from it as from a local URL. `FirstSliceTest` uses a fake `SourceHost` and a real `GitWorkspace` against a local bare repository.

## Risks / Trade-offs

- [The token can push to every branch of the repository] → The refspec is fixed to `asf/<id>`, and the README asks for a protected default branch. GitHub has no installation token that is limited to one branch.
- [The App key in the control plane is a long-lived secret] → It is read from a file at startup, like the service keys, and the README says to restrict the file. No change plans a secret store yet.
- [Branch protection that requires signed commits refuses the push] → The work item is blocked with that reason. Signing, or the Git Data API, can follow if people need it.
- [A GitHub outage leaves work `DELIVERING` for hours, and after 20 attempts until an operator replays the event] → It is the same mechanism as for every other event, and the work item says what it waits for.
- [A cancel arrives after the pull request opened] → The pull request is closed and its branch deleted, and the work item stays `CANCELLED`. A pull request that people saw for a moment is the cheaper error.
- [The base branch moved after the agents started] → The pull request shows a conflict on GitHub. Bringing it up to date is `follow-pull-requests`.
- [Agent reports in the body contain misleading text] → They are marked as the words of agents, as at the gate, and mentions and closing keywords are disarmed.

## Migration Plan

1. Let the old control plane finish its open workflows, as for every change of `dbos.application.version`.
2. Replace the control plane. With no `github` in `config/repositories.yaml`, nothing changes.
3. To deliver: create and install the GitHub App, set `ASF_GITHUB_APP_ID` and `ASF_GITHUB_APP_KEY_FILE`, add `github` to the repository, and restart the control plane. Only work that reaches the end after that is delivered.

The schema `change_delivery` is new, and `DELIVERING` is a new value in a text column, so the old release can still write its tables.

Going back works only while no work item is `DELIVERING`. Remove `github` from the file, let the current work end, then replace the control plane. Open pull requests and their branches stay on GitHub.
