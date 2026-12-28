create table preview (
    id            uuid        primary key,
    work_item_id  uuid        not null,
    repository    text        not null,
    started_by    text        not null,
    started_at    timestamptz not null,
    ends_at       timestamptz not null,
    state         text        not null,
    reason        text,
    -- The claim of the sweep, and from when the preview is to be looked at again.
    claimed_until timestamptz,
    next_check_at timestamptz not null
);

-- One preview of a work item that has not ended.
create unique index preview_live on preview (work_item_id) where state in ('STARTING', 'RUNNING');
create index preview_work_item on preview (work_item_id, started_at);

create table generation (
    preview_id uuid    not null references preview (id),
    number     integer not null,
    digest     text,
    head       text,
    ready      boolean not null,
    removal    boolean not null,
    removed    boolean not null,
    -- The end of what the application printed when it did not start: data of generated code.
    output     text,
    primary key (preview_id, number)
);

-- The requests that left a sandbox of a preview through its proxy.
create table egress_request (
    preview_id  uuid        not null references preview (id),
    generation  integer     not null,
    sequence    bigint      not null,
    requested_at timestamptz not null,
    host        text        not null,
    port        integer     not null,
    decision    text        not null,
    reason      text        not null,
    primary key (preview_id, generation, sequence)
);
