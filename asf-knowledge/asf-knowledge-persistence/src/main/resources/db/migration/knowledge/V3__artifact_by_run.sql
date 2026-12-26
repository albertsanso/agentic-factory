-- The artifacts of one run, for its trace.
create index artifact_by_run on artifact (run_id, seq) where run_id is not null;
