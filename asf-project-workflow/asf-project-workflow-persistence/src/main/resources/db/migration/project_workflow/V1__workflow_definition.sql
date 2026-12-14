-- A published version of a workflow. Rows are inserted once and never updated or deleted.
create table workflow_definition (
    name         text        not null,
    version      text        not null,
    published_at timestamptz not null default now(),
    primary key (name, version)
);

create table workflow_stage (
    workflow_name     text    not null,
    workflow_version  text    not null,
    position          integer not null,
    stage_id          text    not null,
    agent_role        text    not null,
    -- Where defects lead back to and how often; both null if they lead nowhere.
    rework_stage      text,
    rework_max_rounds integer,
    primary key (workflow_name, workflow_version, position),
    foreign key (workflow_name, workflow_version) references workflow_definition (name, version)
);

-- The workflow that was built in before, so that work from before has it whatever the files say.
insert into workflow_definition (name, version) values ('simple', '1.0.0');
insert into workflow_stage
    (workflow_name, workflow_version, position, stage_id, agent_role, rework_stage, rework_max_rounds)
values ('simple', '1.0.0', 0, 'implement', 'coder', null, null),
       ('simple', '1.0.0', 1, 'test', 'tester', 'implement', 3);
