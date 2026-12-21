-- The exit criteria of a stage; all null if it has none. The checks are joined with commas.
alter table workflow_stage add column exit_checks text;
alter table workflow_stage add column exit_fail_on text;
alter table workflow_stage add column exit_min_coverage integer;
