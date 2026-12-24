-- Whether the merged branch holds commits of people, other than merges of the base branch. Null before the merge, if
-- the commits could not be read, and for merges from before this migration.
alter table change_set add column people_committed boolean;
