-- One wait of a work item on people.
create table gate (
    id             uuid        primary key,
    work_item_id   uuid        not null,
    stage          text        not null,
    run_id         uuid        not null,
    requester      text        not null,
    tier           int         not null,
    -- Role names, separated by commas.
    required_roles text        not null,
    -- SHA-256 of the change that is decided about.
    change_digest  text        not null,
    -- Copied when the gate opened, as JSON.
    evidence       text        not null,
    opened_at      timestamptz not null,
    status         text        not null
);

create index gate_by_work_item on gate (work_item_id, opened_at);
create index gate_open on gate (opened_at) where status = 'OPEN';

-- The record of who decided what. Rows are only ever inserted.
create table gate_decision (
    gate_id       uuid        not null references gate (id),
    role          text        not null,
    approver      text        not null,
    approved      boolean     not null,
    comment       text,
    change_digest text        not null,
    decided_at    timestamptz not null,
    primary key (gate_id, role),
    unique (gate_id, approver)
);

create function refuse_change_of_decision() returns trigger language plpgsql as $$
begin
    raise exception 'Decisions of gates cannot be changed or deleted';
end;
$$;

create trigger gate_decision_is_final
    before update or delete on gate_decision
    for each row execute function refuse_change_of_decision();

create trigger gate_decisions_are_kept
    before truncate on gate_decision
    for each statement execute function refuse_change_of_decision();
