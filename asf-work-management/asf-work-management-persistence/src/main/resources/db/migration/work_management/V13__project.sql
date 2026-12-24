-- The project that a work item belonged to when it was submitted, for good. Work from before belongs to the default
-- project. The default stays, so that the previous release can still insert work items.
alter table work_item add column project text not null default 'default';
create index work_item_project on work_item (project);
