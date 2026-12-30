-- A notice about a release has no work item.
alter table notice alter column work_item_id drop not null;
alter table notice add column release_project text;
alter table notice add column release_number integer;

-- A release has at most one notice that has not ended.
drop index notice_running;
create unique index notice_running on notice (subject) where kind in ('BLOCKED', 'BUDGET', 'RELEASE') and not ended;
