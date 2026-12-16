-- The published versions of agents. They are only ever added. "settings" holds the tools, limit and rules as JSON.
create table agent_version (
    role         text        not null,
    version      text        not null,
    model        text        not null,
    effort       text        not null,
    prompt       text        not null,
    settings     text        not null,
    content_hash text        not null,
    published_at timestamptz not null default now(),
    primary key (role, version)
);

-- The version of each role that a work item uses.
create table agent_pin (
    work_item_id uuid not null,
    role         text not null,
    version      text not null,
    primary key (work_item_id, role)
);

-- What ran before versions existed counts as 1.0.0, which is what the definitions of that time are published as.
alter table run add column agent_version text not null default '1.0.0';
alter table run alter column agent_version drop default;

insert into agent_pin (work_item_id, role, version)
select distinct work_item_id, agent_role, '1.0.0' from run;
