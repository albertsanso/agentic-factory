-- The projects that people set up. Repositories that no row names belong to the default project, which has no row.
create table project (
    key              text    primary key check (key <> 'default'),
    name             text    not null,
    risk_class       text    not null,
    -- The version that new intents follow.
    workflow_name    text    not null,
    workflow_version text    not null,
    -- Null where the default of the factory applies.
    work_item_usd    numeric,
    run_usd          numeric,
    -- Counts the changes, so that nobody overwrites what they have not seen.
    revision         int     not null,
    foreign key (workflow_name, workflow_version) references workflow_definition (name, version)
);

-- The key is the repository: it belongs to one project at most.
create table project_repository (
    repository  text primary key,
    project_key text not null references project (key)
);

create table project_member (
    project_key text not null references project (key),
    user_name   text not null,
    primary key (project_key, user_name)
);
create index project_member_user on project_member (user_name);

-- Who approves for which role.
create table project_approver (
    project_key text not null,
    role        text not null,
    user_name   text not null,
    primary key (project_key, role, user_name),
    foreign key (project_key, user_name) references project_member (project_key, user_name)
);

-- Roles that a change needs besides those of the policy, each from this tier on.
create table project_approval (
    project_key text not null references project (key),
    role        text not null,
    tier        int  not null,
    primary key (project_key, role)
);

-- What somebody has entered for a project that does not exist yet. Unchecked, as JSON.
create table project_draft (
    key        text        primary key,
    content    text        not null,
    changed_by text        not null,
    changed_at timestamptz not null
);
