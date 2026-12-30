-- One release of a project. The ranges and statements are read and written as a whole.
create table change_delivery.release (
    project text not null,
    number int not null,
    version text not null,
    state text not null,
    revision int not null,
    created_by text not null,
    created_at timestamptz not null,
    reading boolean not null,
    ranges jsonb not null,
    statements jsonb not null,
    notes text,
    primary key (project, number)
);

-- At most one release of a project is open, and a version names one release that was not cancelled.
create unique index release_open on change_delivery.release (project) where state in ('DRAFT', 'IN_SIGN_OFF');
create unique index release_version on change_delivery.release (project, version) where state <> 'CANCELLED';
