create table outbox (
    id           bigint generated always as identity primary key,
    event_id     uuid        not null unique,
    type         text        not null,
    payload      jsonb       not null,
    occurred_at  timestamptz not null default now(),
    published_at timestamptz
);

create index outbox_pending on outbox (id) where published_at is null;
