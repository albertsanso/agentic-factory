-- The task of a plan that a run works on, and the state that all its attempts start from. All of it is null for a run of a
-- whole stage.
alter table agent_execution.run
    add column task           text,
    add column start_commit   text,
    add column start_change   uuid,
    add column start_sha256   text,
    add column start_merge    uuid;

-- The changes of tasks that are to become part of the change of their work item. due_at is the end of the time of the
-- current attempt, or when the next one may start.
create table agent_execution.task_merge (
    id            uuid primary key,
    work_item_id  uuid        not null,
    stage         text        not null,
    task          text        not null,
    run_id        uuid        not null,
    repository    text        not null,
    status        text        not null,
    attempt       integer     not null,
    due_at        timestamptz not null,
    ours_commit   text,
    ours_change   uuid,
    ours_sha256   text,
    files         text[]      not null,
    requested_at  timestamptz not null default now()
);

create index task_merge_due on agent_execution.task_merge (due_at) where status = 'PENDING';
create index task_merge_work_item on agent_execution.task_merge (work_item_id);
