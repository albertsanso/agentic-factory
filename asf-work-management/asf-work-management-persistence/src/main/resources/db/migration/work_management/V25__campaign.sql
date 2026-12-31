create table work_management.campaign (
    id uuid primary key,
    title text not null,
    instructions text not null,
    urgent_reason text,
    criterion_kind text not null,
    criterion_name text not null,
    criterion_ecosystem text,
    criterion_version text,
    criterion_paths text[],
    criterion_revision int not null,
    max_open_per_project int not null,
    max_open int not null,
    max_failed_percent int not null,
    budget_usd numeric,
    status text not null,
    revision bigint not null,
    created_by text not null,
    created_at timestamptz not null,
    started_by text,
    started_at timestamptz,
    stop_cause text,
    stop_reason text
);

create table work_management.campaign_criterion (
    campaign uuid not null references work_management.campaign (id),
    position int not null,
    criterion_id text not null,
    text text not null,
    primary key (campaign, position)
);

create table work_management.campaign_repository (
    campaign uuid not null references work_management.campaign (id),
    position int not null,
    name text not null,
    delivers boolean not null,
    search_state text not null,
    search_reason text,
    matches text not null,
    more boolean not null,
    vulnerability_data text,
    search_attempts int not null,
    claimed_until timestamptz,
    chosen boolean not null,
    pilot boolean not null,
    by_hand boolean not null,
    left_out boolean not null,
    excused boolean not null,
    work_item_id uuid,
    waiting_reason text,
    primary key (campaign, name)
);
