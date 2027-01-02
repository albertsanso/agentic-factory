-- A notice about an action on production is told once, as one about a regression.
drop index notice_once;
create unique index notice_once on notice (subject) where kind in ('GATE', 'RESULT', 'BROKEN_BRANCH', 'REGRESSION', 'ACTION');
