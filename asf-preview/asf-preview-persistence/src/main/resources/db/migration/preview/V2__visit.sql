-- Who opened a preview. Only hashes of the ticket and the cookie are kept.
create table visit (
    ticket_sha256    bytea       primary key,
    cookie_sha256    bytea       unique,
    work_item_id     uuid        not null,
    user_name        text        not null,
    session_sha256   text        not null,
    ticket_expires   timestamptz not null,
    created_at       timestamptz not null default now(),
    seen_generation  integer     not null default 0
);
