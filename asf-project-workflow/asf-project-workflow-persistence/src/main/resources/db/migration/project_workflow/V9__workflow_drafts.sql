-- What only a version from the portal has. Its definition is a row like that of a file, so that the previous release
-- ignores this table.
create table workflow_publication (
    name             text        not null,
    version          text        not null,
    base_name        text        not null,
    base_version     text        not null,
    title            text,
    use_text         text,
    published_by     text        not null,
    published_at     timestamptz not null,
    reason           text        not null,
    -- The difference to the base: three arrays of the same length, and in words each way of less control.
    changed_settings text[]      not null,
    changed_from     text[]      not null,
    changed_to       text[]      not null,
    less_control     text[]      not null,
    retired_by       text,
    retired_at       timestamptz,
    retire_reason    text,
    primary key (name, version),
    foreign key (name, version) references workflow_definition (name, version)
);

-- The changes to a workflow that are not published yet, one for each name. The content may be incomplete, as JSON.
create table workflow_draft (
    name         text        primary key,
    base_name    text        not null,
    base_version text        not null,
    title        text,
    use_text     text,
    content      text        not null,
    projects     text[]      not null,
    -- Counts the changes, so that nobody overwrites what they have not seen.
    revision     int         not null,
    changed_by   text        not null,
    changed_at   timestamptz not null
);

-- The version that a project gets once no iteration holds it, and who published it; null for none.
alter table project add column next_workflow_name text;
alter table project add column next_workflow_version text;
alter table project add column next_workflow_by text;
alter table project add foreign key (next_workflow_name, next_workflow_version)
    references workflow_definition (name, version);
