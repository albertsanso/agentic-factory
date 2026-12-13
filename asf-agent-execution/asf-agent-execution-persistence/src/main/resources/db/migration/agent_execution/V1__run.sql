create table run (
    id           uuid        primary key,
    work_item_id uuid        not null,
    stage        text        not null,
    agent_role   text        not null,
    instructions text        not null,
    status       text        not null,
    attempt      int         not null default 0,
    lease_until  timestamptz,
    result       text,
    requested_at timestamptz not null default now()
);

create index run_claimable on run (requested_at) where status in ('QUEUED', 'RUNNING');
