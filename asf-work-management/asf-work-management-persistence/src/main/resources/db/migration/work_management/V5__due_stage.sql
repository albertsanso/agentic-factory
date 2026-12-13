-- The stage that became due while the work item was paused.
alter table work_item add column due_stage text;
