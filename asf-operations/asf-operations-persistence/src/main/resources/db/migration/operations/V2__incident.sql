-- Something wrong in production. Its alerts are as their sender described them.
create table operations.incident (
    id uuid primary key,
    repository text not null,
    fingerprint text not null,
    opened_at timestamptz not null,
    state text not null,
    alerts jsonb not null,
    received int not null,
    version bigint not null
);

create unique index incident_open on operations.incident (repository, fingerprint) where state <> 'CLOSED';
create index incident_of_repository on operations.incident (repository, opened_at);
