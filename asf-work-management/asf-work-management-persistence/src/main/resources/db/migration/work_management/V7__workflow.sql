-- The workflow version that a work item follows. Work from before followed the built-in one. The defaults stay,
-- so that the previous release can still insert work items.
alter table work_item add column workflow_name text not null default 'simple';
alter table work_item add column workflow_version text not null default '1.0.0';
