-- The changes of the switch that stops all automatic merging. Rows are only ever inserted; the one with the highest
-- sequence counts, and without one automatic merging runs.
create table automatic_merge_switch (
    -- Of two changes at once, one takes the number and the other is refused.
    sequence    int         primary key,
    stopped     boolean     not null,
    actor       text        not null,
    switched_at timestamptz not null,
    -- Why a stop was lifted; null for a stop.
    reason      text
);

create function refuse_change_of_switch() returns trigger language plpgsql as $$
begin
    raise exception 'The changes of the switch of automatic merging cannot be changed or deleted';
end;
$$;

create trigger automatic_merge_switch_is_final
    before update or delete on automatic_merge_switch
    for each row execute function refuse_change_of_switch();

create trigger automatic_merge_switches_are_kept
    before truncate on automatic_merge_switch
    for each statement execute function refuse_change_of_switch();

-- Every merge without a person, drawn for review or not, one for each work item.
create table merge_sample (
    work_item_id uuid        primary key,
    project      text        not null,
    requester    text        not null,
    merge_commit text        not null,
    merged_at    timestamptz not null,
    state        text        not null,
    decided_by   text,
    decided_at   timestamptz,
    description  text
);

create index merge_sample_waiting on merge_sample (project, merged_at) where state = 'WAITING';
