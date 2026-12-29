create table change_delivery.build_failure (
    github text not null,
    commit_id text not null,
    state text not null,
    repeated boolean not null,
    found_at timestamptz not null,
    judged_at timestamptz,
    primary key (github, commit_id)
);

create index build_failure_newest on change_delivery.build_failure (github, found_at desc);

create table change_delivery.build_failure_check (
    github text not null,
    commit_id text not null,
    position int not null,
    name text not null,
    url text,
    primary key (github, commit_id, position),
    foreign key (github, commit_id) references change_delivery.build_failure on delete cascade
);
