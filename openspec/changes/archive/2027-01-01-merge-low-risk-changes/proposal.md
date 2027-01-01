# Proposal

## Why

A person has to merge every change, also one that touches only documentation or tests. For tiers 0 and 1 the overview wants the factory to merge on its own, once its results justify that. Today it cannot merge at all, and nobody would learn whether what it merged was good.

## What Changes

- A project can let the factory merge its pull requests up to tier 0 or up to tier 1. It is off everywhere until an operator with the approver role `security` turns it on. The default project cannot have it.
- The factory merges at the exact commit that it delivered and verified, once every check that the repository names has passed and nothing asks for a person: no commit, review or draft by people, no finding of medium severity or higher, no missing approval. Otherwise the pull request waits for people as before, and says why.
- One switch stops automatic merging in the whole factory at once. Operators and security approvers can use it; only an operator with the role `security` lifts it.
- The factory draws a configured share of these merges, at first all of them, for review by a code owner afterwards. A defect found there counts against the agent version that wrote the change. If too many reviews wait, automatic merging in that project waits too.
- **BREAKING** for readers of the figures: acceptance counts an automatic merge only once a person has reviewed it.

Not included: reverting or repairing a merged change, updating a branch that is behind, GitHub's own auto-merge and merge queue, new path rules for tier 1, turning automatic merging on by the figures alone, messages in Slack about reviews.

## Capabilities

### New Capabilities

- `automatic-merge`: merging low-risk changes without a person, stopping it, and reviewing samples of it

### Modified Capabilities

- `change-delivery`: the system merges, but only under the rules of `automatic-merge`
- `project-setup`: who may turn automatic merging on, and what it needs
- `agent-canaries`: a defect found in a merged change counts as a failure of the version that wrote it
- `factory-reporting`: acceptance without changes for merges that no person decided, and reviews among the pending decisions
- `audit-trail`: automatic merges, the switch and the reviews
- `web-portal`: the setting, the switch, why a pull request waits, and the reviews

## Impact

- **Affected:** `asf-governance` (decision, switch, reviews), `asf-change-delivery` (the merge), `asf-project-workflow` (setting), `asf-agent-execution` (defects of a version), `asf-work-management` (figures, overview), `asf-control-plane-runtime`, `portal`. New tables and columns in four schemas. No workflow step changes, so `dbos.application.version` stays.
- **For operators:** the GitHub App needs no new permission. Where the base branch requires a review, the App must be allowed to bypass that one rule.
- **Roadmap phase:** 4
- **Depends on:** `deliver-pull-requests`, `follow-pull-requests`, `evaluate-agents`, `add-review-agents`, `record-audit-trail`
