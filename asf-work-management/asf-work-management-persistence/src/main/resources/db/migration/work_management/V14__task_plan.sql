-- The tasks of a work item whose workflow plans them. The work item waits for the pass, which looks like a run and is none.
create table work_management.task_plan (
    work_item_id  uuid    primary key references work_management.work_item (id),
    stage         text    not null,
    plan_run      uuid    not null,
    max_parallel  integer not null,
    pass          uuid    not null,
    ended         boolean not null
);

create table work_management.plan_task (
    work_item_id  uuid    not null references work_management.task_plan (work_item_id),
    position      integer not null,
    id            text    not null,
    title         text    not null,
    depends_on    text[]  not null,
    criteria      text[]  not null,
    state         text    not null,
    runs          uuid[]  not null,
    result        uuid,
    merge         uuid,
    files         text[]  not null,
    resolving     boolean not null,
    included      text[]  not null,
    reason        text,
    primary key (work_item_id, position),
    unique (work_item_id, id)
);
