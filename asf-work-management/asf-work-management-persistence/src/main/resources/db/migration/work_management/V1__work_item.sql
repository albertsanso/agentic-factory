create table intent (
    id          uuid        primary key,
    channel     text        not null,
    requester   text        not null,
    text        text        not null,
    received_at timestamptz not null
);

create table work_item (
    id             uuid primary key,
    intent_id      uuid not null references intent (id),
    description    text not null,
    status         text not null,
    stage          text,
    blocked_reason text
);
