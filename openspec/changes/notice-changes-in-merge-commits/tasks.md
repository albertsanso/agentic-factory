# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it.

## 1. Compare merge commits

- [x] 1.1 Read the IDs of the parents of a commit in `SourceHost.commits`. Verify in `GitHubSourceHostTest`.
- [x] 1.2 Add `Workspace.redoMerge` and implement it in `GitWorkspace`. Verify in a test with real repositories a clean merge, an edited one, a file that the base branch renamed, a resolved conflict, a file removed on one side, a binary file, and a commit that does not exist.
- [x] 1.3 Add `ConflictResolution`, pure. Verify in unit tests each rule of decision 3, and text between conflicts that also occurs inside them.
- [x] 1.4 Use them in `CheckPullRequestCommandHandler` after the merge is recorded. Verify in `CheckPullRequestTest` a clean merge, a conflict that keeps the change, one that alters it, an edited clean merge, a merge whose parents are the other way round, one that cannot be compared, and a platform that fails.
- [x] 1.5 Verify in `PullRequestIT` with `FakeGitHub` a merge commit that resolves a conflict and keeps the change, and one that alters it.

## 2. Documentation

- [x] 2.1 Update the definition of acceptance and the Git version in the README, and the `AGENTS.md` of the changed modules. Verify with `openspec validate --all --strict`.
