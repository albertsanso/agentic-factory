-- Sessions of the portal. Only hashes: neither the value in the cookie nor the API token can be read here.
create table session (
    value_sha256 bytea       primary key,
    token_sha256 bytea       not null,
    started_at   timestamptz not null default now(),
    ends_at      timestamptz not null
);

create index session_by_end on session (ends_at);
