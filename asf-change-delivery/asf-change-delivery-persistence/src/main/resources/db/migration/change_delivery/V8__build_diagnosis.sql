create table change_delivery.build_diagnosis (
    work_item_id uuid primary key,
    repository text not null,
    github text not null,
    number int,
    url text,
    commit_id text not null,
    branch text,
    since_commit text,
    state text not null,
    build jsonb,
    comment_url text,
    reason text,
    created_at timestamptz not null
);

create unique index build_diagnosis_of_pull_request on change_delivery.build_diagnosis (github, number)
    where number is not null and state not in ('POSTED', 'WITHDRAWN');

create unique index build_diagnosis_of_branch on change_delivery.build_diagnosis (github, branch)
    where number is null and state not in ('POSTED', 'WITHDRAWN');

create index build_diagnosis_commit on change_delivery.build_diagnosis (github, commit_id);
