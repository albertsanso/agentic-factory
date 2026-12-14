-- No reference to run: it would make the insert wait for the lock on the run.
create table model_call (
    id          uuid        primary key,
    run_id      uuid        not null,
    answered_at timestamptz not null
);

create index model_call_by_run on model_call (run_id);

create table model_usage (
    call_id               uuid    not null references model_call (id),
    position              int     not null,
    model                 text    not null,
    input_tokens          bigint  not null,
    cache_write_5m_tokens bigint  not null,
    cache_write_1h_tokens bigint  not null,
    cache_read_tokens     bigint  not null,
    output_tokens         bigint  not null,
    cost_usd              numeric,
    primary key (call_id, position)
);
