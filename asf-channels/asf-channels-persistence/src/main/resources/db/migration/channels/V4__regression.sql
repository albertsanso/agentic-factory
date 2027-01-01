-- A notice about a regression after a deployment has no work item.
alter table notice add column check_id uuid;

drop index notice_once;
create unique index notice_once on notice (subject) where kind in ('GATE', 'RESULT', 'BROKEN_BRANCH', 'REGRESSION');
