# Proposal

## Why

Teams plan their work in an issue tracker, but work of the factory starts only over its own API or portal. Whoever wrote the issue copies it by hand, and nobody who reads the issue sees what became of it.

## What Changes

- A person sets a configured label on a GitHub issue, and the factory starts one work item from its title and description. That person is the requester.
- The issue shows where the work is, in one comment that is kept current, with a link to the portal.
- A question of an agent is posted in the issue. The requester answers with a comment, and the work goes on.
- The issue says when the specification waits for approval, when the pull request opens and when the work ends without one.
- The pull request names the issue and closes it when people merge it.
- Limit how much work the issues of one repository can have open, so that a label set on many issues at once does not start all of them.

Not included:

- Jira and other trackers. The core does not know GitHub, so another adapter can follow as a change of its own.
- Approving anything by a comment. Specifications and changes are approved in the portal, the API or Slack.
- Issues as requirements of the backlog, and reviews, tests or diagnoses from issues.
- Cancelling work by removing the label or closing the issue.

## Capabilities

### New Capabilities

- `issue-tracker-sync`: work from issues, and its progress and questions in them

### Modified Capabilities

- `change-delivery`: the pull request of work from an issue names and closes it
- `audit-trail`: the provenance of a change leads to its issue
- `web-portal`: a work item shows its issue

## Impact

- **Affected:** new `asf-issue-tracking` (`-core`, `-persistence`, `-adapter-github`) with a schema of its own; new `asf-platform-github` with the App and HTTP code that `asf-change-delivery-adapter-github` has today; `asf-work-management` (intake for another context, issue of an intent, migration), `asf-governance` (open gate of a work item, provenance), `asf-change-delivery` (description), `asf-control-plane-runtime`, `portal`, `README.md`.
- **New for operators:** the permission *Issues: read and write* of the GitHub App, `issues` in `config/repositories.yaml`, and the GitHub login of each user who may start work. Nothing changes for those who configure no `issues`.
- **Roadmap phase:** 3
- **Depends on:** `specify-intents`, `deliver-pull-requests`, `set-up-projects`, `add-web-portal`

## Decided

The owner decided on 2026-12-31:

- **GitHub Issues come first**, not Jira as the structure proposal assumes. The App, polling and the logins of users exist already.
- **Questions are posted in the issue and answered there.** Slack gets only a link, but who reads an issue can normally read the code too.
- **Specifications are approved in the portal.** The issue links to them.
- **Whoever sets the label is the requester**, not who wrote the issue. They vouch for its text, so issues of outsiders can become work.
