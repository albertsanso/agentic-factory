create table notice (
    id               uuid        primary key,
    kind             text        not null,
    -- What two events have in common if they are about the same thing.
    subject          text        not null,
    work_item_id     uuid        not null,
    gate_id          uuid,
    result           text,
    pull_request_url text,
    budget_scope     text,
    budget_usd       numeric,
    cost_usd         numeric,
    created_at       timestamptz not null,
    seen_blocked     boolean     not null,
    reminded_at      timestamptz,
    escalated_at     timestamptz,
    ended            boolean     not null,
    settled          boolean     not null,
    -- The claim of the sweep, and from when the notice is to be looked at again.
    claimed_until    timestamptz,
    next_check_at    timestamptz not null
);

-- A gate and a result have one notice for good.
create unique index notice_once on notice (subject) where kind in ('GATE', 'RESULT');
-- A work item has at most one notice of being blocked, and one of a used up budget, that has not ended.
create unique index notice_running on notice (subject) where kind in ('BLOCKED', 'BUDGET') and not ended;
create index notice_due on notice (next_check_at) where not settled;
create index notice_gate on notice (gate_id) where gate_id is not null;

create table message (
    notice_id  uuid        not null references notice (id),
    user_name  text        not null,
    kind       text        not null,
    state      text        not null,
    channel    text,
    message_id text,
    shown      text,
    created_at timestamptz not null,
    sent_at    timestamptz,
    attempts   integer     not null,
    not_before timestamptz,
    primary key (notice_id, user_name, kind)
);

-- The events that made or joined a notice, so that a repeated one makes none.
create table notice_event (
    event_id  uuid primary key,
    notice_id uuid not null references notice (id)
);
