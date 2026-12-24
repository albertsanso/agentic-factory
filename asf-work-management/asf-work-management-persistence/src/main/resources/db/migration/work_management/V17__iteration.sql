create table iteration (
    project                 text        not null,
    number                  integer     not null,
    goal                    text        not null,
    weeks                   integer     not null,
    review_hours            numeric     not null,
    agent_budget_usd        numeric     not null,
    review_minutes          integer     not null,
    cost_per_work_item_usd  numeric     not null,
    status                  text        not null,
    revision                integer     not null,
    -- The last time that somebody asked for approval of the scope; null if the plan changed since.
    submitted_digest        text,
    submitted_roles         text[],
    submitted_by            text,
    submitted_at            timestamptz,
    -- The version that its work follows; null before it starts.
    workflow_name           text,
    workflow_version        text,
    started_at              timestamptz,
    ends_at                 timestamptz,
    ended_at                timestamptz,
    closed_at               timestamptz,
    primary key (project, number)
);

-- At most one that is planned, and one that is active or in review, for each project.
create unique index iteration_planned on iteration (project) where status in ('PLANNED', 'SUBMITTED');
create unique index iteration_running on iteration (project) where status in ('ACTIVE', 'IN_REVIEW');

create table iteration_commitment (
    project      text    not null,
    number       integer not null,
    position     integer not null,
    requirement  integer not null,
    version      integer not null,
    -- Null for what the factory chose.
    chosen_by    text,
    carried_over boolean not null,
    primary key (project, number, position),
    unique (project, number, requirement),
    foreign key (project, number) references iteration (project, number),
    foreign key (project, requirement, version) references requirement_version (project, number, version)
);

-- What a person took out of the plan, so that no proposal puts it back.
create table iteration_removal (
    project     text    not null,
    number      integer not null,
    requirement integer not null,
    removed_by  text    not null,
    primary key (project, number, requirement),
    foreign key (project, number) references iteration (project, number)
);

create table iteration_decision (
    project    text        not null,
    number     integer     not null,
    position   integer     not null,
    role       text        not null,
    person     text        not null,
    approved   boolean     not null,
    comment    text,
    decided_at timestamptz not null,
    primary key (project, number, position),
    foreign key (project, number) references iteration (project, number)
);

-- Work of an earlier iteration that goes on in this one, with what it had cost when it joined.
create table iteration_carried_work (
    project      text    not null,
    number       integer not null,
    work_item_id uuid    not null references work_item (id),
    cost_usd     numeric not null,
    primary key (project, number, work_item_id),
    foreign key (project, number) references iteration (project, number)
);
