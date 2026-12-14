alter table outbox
    add column attempts        int         not null default 0,
    add column next_attempt_at timestamptz not null default now(),
    add column failed_at       timestamptz,
    add column last_error      text;

drop index outbox_pending;
create index outbox_pending on outbox (next_attempt_at, id) where published_at is null and failed_at is null;
create index outbox_published on outbox (published_at) where published_at is not null;
