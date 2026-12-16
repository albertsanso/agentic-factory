-- One row per tool call, without the content of its arguments or result. No reference to run: it would make
-- the insert wait for the lock on the run.
create table tool_call (
    id               uuid        primary key,
    run_id           uuid        not null,
    attempt          int         not null,
    call_id          text,
    tool             text        not null,
    admitted_at      timestamptz not null,
    decision         text        not null,
    reason           text,
    arguments_size   bigint      not null,
    arguments_sha256 text        not null,
    outcome          text,
    duration_ms      bigint,
    result_size      bigint,
    result_sha256    text
);

create unique index tool_call_by_key on tool_call (run_id, attempt, call_id) where call_id is not null;
create index tool_call_by_attempt on tool_call (run_id, attempt);
create index tool_call_unfinished on tool_call (run_id) where decision = 'ALLOWED' and outcome is null;

-- The results that a repeated call is answered with, only while the attempt runs. Bytes, as the output of a
-- command may hold a NUL, which text does not take.
create table tool_call_result (
    tool_call_id uuid  primary key references tool_call (id),
    content      bytea not null
);
