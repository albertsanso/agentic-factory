# Design

## Context

After a merge was recorded, `CheckPullRequestCommandHandler` reads the commits of the pull request and stores `people_committed`. A commit that the factory did not push counts if it has one parent. A commit with several parents never counts, whatever it holds.

What is at hand:

- `SourceHost.commits` reads the parents of each commit and keeps their number only. `SourceHost.mergeBase` answers for any two commits.
- `Workspace.importBranch` gives the change between two commits as a patch.
- `ChangeSet.digest` is the SHA-256 of the patch that the factory last delivered, against the base commit of that time. The patch itself belongs to agent execution.

## Goals / Non-Goals

**Goals:**

- A merge commit in which a person altered the change counts; one that only brings in the base branch does not, with or without a conflict.
- What cannot be compared is unknown, and never delays the merge.

**Non-Goals:**

- Judging how much was altered, or showing it.
- Looking again at pull requests that were merged before.

## Decisions

### 1. Redo each merge, instead of comparing the final change with the delivered one

For each merge commit `M` of a person, with the parent `B` on the branch and the parent `T` from the base branch, Git merges `B` and `T` again, and the result is compared with `M`. What differs is what the person did by hand.

*Alternative, the digest:* it differs as soon as the base branch moves, because a patch holds line numbers, context and blob IDs. It can only prove that nothing moved, and the merges in question are those after something did.

*Alternative, the change of the merged head against its merge base compared with the delivered patch, without line numbers and context:* it needs no new call, as `importBranch` gives both. It is wrong in cases that Git merges without anybody's help: the base branch renamed a file that the factory edited, or took over a part of the change. Both look altered. It also misses an alteration that a later round of the factory took over, although a commit of a person in the same place counts.

*Alternative, one comparison for the whole branch:* the same loss. Going commit by commit keeps the rule of today, that any commit of a person counts, and only refines which merge commits are one.

### 2. Without a conflict, the merge must be exactly what Git makes

A clean merge has one result. Any other tree means that a person edited files in the merge commit, and counts, also in a file that the factory did not touch: the same edit in a commit of its own counts too.

### 3. With a conflict, the lines of the change must have survived

Where the base branch touched the same lines, Git has no result to compare with, and a person had to choose. What does not conflict must still be as Git merges it. For each conflict, Git gives three versions of the lines: of the branch, of the common ancestor and of the base branch. The resolution keeps the change if

- it is the version of the branch, or
- every line that the branch added is there, in the same order, and every other line comes from one of the two sides, and no line that the branch removed is back.

So the version of the branch, and both versions one after the other in either order, keep the change. Taking the version of the base branch, dropping a line, or writing a line that neither side has, alters it. A line that combines two edits of the same line is a new line: the person wrote it, and what the factory delivered is no longer there. If the branch only removed lines and the base branch rewrote them, only the version of the branch keeps the change.

A file that conflicts as a whole (binary, or removed on one side and edited on the other) keeps the change if it is as on the branch.

### 4. The adapter redoes the merge, the core judges it

`Workspace.redoMerge` returns facts: whether everything that did not conflict is as Git merges it, and for each file with conflicts its parts and what the person made of it. `ConflictResolution` in the core holds the rule of decision 3, pure and tested without Git.

`importBranch` cannot serve: it gives patches, and has no three versions. The new call uses `git merge-tree --write-tree --merge-base`, the merge that Git itself and the platform make, without a checkout, on four commits that are fetched without their history. The merge base comes from `SourceHost.mergeBase`. The markers are made 40 characters long, so that no file is taken for one with conflicts because of its content. `SourceHost.Commit` holds the IDs of the parents instead of their number.

### 5. Which parent is the branch

The parent that is a commit of the pull request is the branch, the other the base branch. The order of the parents does not matter, so somebody who merged the other way round is judged the same. If both or neither belong to the pull request, or there are more than two, the merge brings in something else, and the comparison is not made. A merge of another branch brings the commits of people with it, and these count already.

### 6. Unknown stays unknown

The comparison runs where the commits are read today: after the merge was recorded, once. Any failure (the platform, a commit that is gone, a file over `asf.max-change-size`, an old Git) leaves `people_committed` null. A commit of a person with one parent decides without a comparison, so nothing is fetched then.

## Risks / Trade-offs

- [A person resolves the conflict by combining both edits in one line, as they must, and the pull request counts as not accepted] → Intended: the delivered line is gone. The list names the reason, so people can judge.
- [Both sides replaced the same line and both versions were kept, which is rarely right] → Counts as kept: the lines of the factory are there.
- [A person merged with other settings than the defaults, such as another strategy, and got another clean result] → Counts as altered. Rare, and the platform's own button uses the defaults.
- [Several merge bases, after merges in both directions] → The platform names one, so a conflict may appear that the person did not have. The rule for conflicts then decides, which accepts what kept the change.
- [Many merges on a long branch: one clone with four commits for each] → The merge is recorded before, and the first altered one ends it.
- [If the comparison fails, but an earlier feedback made the author of the merge known] → `people_committed` is null, but `PullRequestEnd` takes known authors as commits of people, as it does today if the commits cannot be read. It is kept for merges from before the column existed.

## Migration Plan

Deploy the control plane. No migration of the database. `people_committed` of earlier merges stays as it is. To go back, deploy the previous release: it counts merge commits as no change again.
