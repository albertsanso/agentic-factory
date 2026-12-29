alter table notice add column commit_id text;
alter table notice add column author text;

drop index notice_once;
create unique index notice_once on notice (subject) where kind in ('GATE', 'RESULT', 'BROKEN_BRANCH');
