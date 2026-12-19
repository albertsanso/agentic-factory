-- The run whose outcome a work item waits for. Items from before have none and accept any.
alter table work_item add column run_id uuid;
