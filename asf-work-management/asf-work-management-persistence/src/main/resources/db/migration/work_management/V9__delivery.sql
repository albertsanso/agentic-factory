-- Set from the request for delivery until the work item is done; kept while it is blocked in delivery, so that a
-- retry delivers again instead of running an agent.
alter table work_item add column delivering boolean not null default false;
