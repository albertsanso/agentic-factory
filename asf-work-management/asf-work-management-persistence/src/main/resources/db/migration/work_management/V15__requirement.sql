-- One row for each project that has requirements. Whoever changes requirements or iterations of the project holds a
-- lock on it, and takes the numbers from it: a number tells nothing about other projects.
create table project_planning (
    project          text    primary key,
    last_requirement integer not null default 0,
    last_iteration   integer not null default 0
);

create table requirement (
    project                   text    not null,
    number                    integer not null,
    level                     text    not null,
    parent                    integer,
    priority                  integer,
    owner                     text    not null,
    revision                  integer not null,
    -- The version whose work starts once nothing holds it back; null while none may start.
    in_force_version          integer,
    in_force_iteration        integer,
    in_force_workflow_name    text,
    in_force_workflow_version text,
    primary key (project, number)
);

create table requirement_version (
    project      text        not null,
    number       integer     not null,
    version      integer     not null,
    title        text        not null,
    description  text        not null,
    repository   text,
    depends_on   integer[]   not null,
    author       text        not null,
    written_at   timestamptz not null,
    is_split     boolean     not null,
    -- Null for a split that an agent made.
    split_author text,
    primary key (project, number, version),
    foreign key (project, number) references requirement (project, number)
);

create table requirement_criterion (
    project  text    not null,
    number   integer not null,
    version  integer not null,
    position integer not null,
    id       text    not null,
    text     text    not null,
    primary key (project, number, version, position),
    unique (project, number, version, id),
    foreign key (project, number, version) references requirement_version (project, number, version)
);

create table requirement_slice (
    project    text    not null,
    number     integer not null,
    version    integer not null,
    position   integer not null,
    id         text    not null,
    title      text    not null,
    text       text    not null,
    criteria   text[]  not null,
    depends_on text[]  not null,
    primary key (project, number, version, position),
    unique (project, number, version, id),
    foreign key (project, number, version) references requirement_version (project, number, version)
);

-- What a work item implements of a requirement of its project; all null for work that people asked for by itself, and
-- for what the previous release inserts.
alter table work_item add column requirement integer;
alter table work_item add column requirement_version integer;
alter table work_item add column requirement_slice text;
alter table work_item add column requirement_criteria text[];
alter table work_item add column requirement_iteration integer;
create index work_item_requirement on work_item (project, requirement) where requirement is not null;

-- What covered the criteria of a requirement when a work item of it was done.
create table criterion_coverage (
    work_item_id uuid    not null references work_item (id),
    criterion    text    not null,
    covered      boolean not null,
    tests        text[]  not null,
    primary key (work_item_id, criterion)
);
