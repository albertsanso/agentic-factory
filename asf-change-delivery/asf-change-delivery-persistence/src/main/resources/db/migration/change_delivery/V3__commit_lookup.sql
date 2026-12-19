-- Which work item a commit belongs to: the merge commit of its pull request, or a commit that the factory pushed.
create index change_set_by_merge_commit on change_set (merge_commit) where merge_commit is not null;
create index change_set_factory_commit_by_commit on change_set_factory_commit (commit_id);
