-- What an agent was asked to propose for the scope of an iteration. The ID takes the place of a work item in its run.
create table iteration_proposal (
    id           uuid        primary key,
    project      text        not null,
    iteration    integer     not null,
    requested_by text        not null,
    requested_at timestamptz not null,
    -- That of the plan when it was asked for.
    revision     integer     not null,
    candidates   jsonb       not null,
    left_out     integer[]   not null,
    status       text        not null,
    reason       text,
    judgments    jsonb       not null,
    deferrals    jsonb       not null,
    foreign key (project, iteration) references iteration (project, number)
);

create index iteration_proposal_iteration on iteration_proposal (project, iteration);
create unique index iteration_proposal_running on iteration_proposal (project, iteration) where status = 'RUNNING';
