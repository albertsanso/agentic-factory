-- The bytes of artifacts, once per SHA-256. Written in the transaction of the artifact that first holds them.
create table artifact_content (
    sha256  text  primary key,
    content bytea not null
);

-- A published version of a type: its JSON Schema never changes.
create table artifact_type (
    type         text not null,
    version      text not null,
    schema       text not null,
    content_hash text not null,
    primary key (type, version)
);

-- One output of a run, or of delivery. Immutable: a later round of a stage adds a version.
create table artifact (
    seq            bigint generated always as identity,
    id             uuid        primary key,
    work_item_id   uuid        not null,
    stage          text        not null,
    type           text        not null,
    version        integer     not null,
    -- Null for an artifact that no run produced.
    run_id         uuid,
    attempt        integer     not null default 0,
    schema_version text        not null,
    sha256         text        not null,
    size           bigint      not null,
    -- Small facts about the content as JSON, for readers that do not fetch it.
    attributes     text        not null default '{}',
    created_at     timestamptz not null default now(),
    unique (work_item_id, type, stage, version)
);

create unique index artifact_by_seq on artifact (seq);
create index artifact_by_work_item on artifact (work_item_id, type, seq);
