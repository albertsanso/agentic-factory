alter table run add column output text;

create index run_by_work_item on run (work_item_id, requested_at);
