-- The journal of what people did and of the milestones of work. Rows are only ever inserted.
create table audit_entry (
    -- The order of writing. Transactions that run at the same time can commit in another order, so a gap proves nothing.
    seq          bigint generated always as identity primary key,
    event_id     uuid        not null unique,
    recorded_at  timestamptz not null,
    type         text        not null,
    work_item_id uuid,
    run_id       uuid,
    actor        text,
    -- API (a user of the factory) or GITHUB (an account of the source host).
    actor_source text,
    -- The fields that the type names, as JSON. Never content.
    detail       text        not null
);

create index audit_entry_by_work_item on audit_entry (work_item_id, seq);
create index audit_entry_by_run on audit_entry (run_id, seq) where type = 'TranscriptRead';

create function refuse_change_of_audit_entry() returns trigger language plpgsql as $$
begin
    raise exception 'Entries of the audit journal cannot be changed or deleted';
end;
$$;

create trigger audit_entry_is_final
    before update or delete on audit_entry
    for each row execute function refuse_change_of_audit_entry();

create trigger audit_entries_are_kept
    before truncate on audit_entry
    for each statement execute function refuse_change_of_audit_entry();
