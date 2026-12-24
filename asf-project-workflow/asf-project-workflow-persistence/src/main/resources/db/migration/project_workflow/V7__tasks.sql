-- How many tasks of a plan a stage runs at the same time; null if one agent does all of it.
alter table workflow_stage add column tasks_max_parallel integer;
