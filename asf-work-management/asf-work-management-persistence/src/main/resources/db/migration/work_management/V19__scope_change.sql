-- A change of the scope of an active iteration, for one requirement.
create table scope_change (
    project          text        not null,
    iteration        integer     not null,
    id               integer     not null,
    requirement      integer     not null,
    -- Null for a requirement that the iteration did not have, and for one that is taken out.
    from_version     integer,
    to_version       integer,
    status           text        not null,
    submitted_digest text        not null,
    submitted_roles  text[]      not null,
    submitted_by     text        not null,
    submitted_at     timestamptz not null,
    primary key (project, iteration, id),
    foreign key (project, iteration) references iteration (project, number),
    foreign key (project, requirement) references requirement (project, number)
);

create unique index scope_change_submitted on scope_change (project, iteration, requirement) where status = 'SUBMITTED';

-- What happens to each affected work item that was not done.
create table scope_change_work (
    project      text    not null,
    iteration    integer not null,
    change       integer not null,
    work_item_id uuid    not null references work_item (id),
    cancelled    boolean not null,
    primary key (project, iteration, change, work_item_id),
    foreign key (project, iteration, change) references scope_change (project, iteration, id)
);

create table scope_change_decision (
    project    text        not null,
    iteration  integer     not null,
    change     integer     not null,
    position   integer     not null,
    role       text        not null,
    person     text        not null,
    approved   boolean     not null,
    comment    text,
    decided_at timestamptz not null,
    primary key (project, iteration, change, position),
    foreign key (project, iteration, change) references scope_change (project, iteration, id)
);
