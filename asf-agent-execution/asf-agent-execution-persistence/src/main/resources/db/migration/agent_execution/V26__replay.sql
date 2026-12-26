-- A replay repeats a run of a work item: which one, who asked, and whether its pinned change needs a three-way merge,
-- which an imported one can. An earlier release writes none of these.
alter table run add column replay_of uuid;
alter table run add column requested_by text;
alter table run add column start_three_way boolean not null default false;

create index run_by_replay_of on run (replay_of) where replay_of is not null;
-- One unfinished replay of a run at a time.
create unique index run_unfinished_replay on run (replay_of)
    where replay_of is not null and status in ('QUEUED', 'RUNNING');
