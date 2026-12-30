-- What an agent was asked to draft as the notes of a release.
create table change_delivery.release_draft (
    id uuid primary key,
    project text not null,
    number int not null,
    requested_by text not null,
    requested_at timestamptz not null,
    state text not null,
    text text,
    mentioned jsonb not null,
    failure text
);

create index release_draft_of on change_delivery.release_draft (project, number, requested_at);
create unique index release_draft_running on change_delivery.release_draft (project, number) where state = 'RUNNING';
