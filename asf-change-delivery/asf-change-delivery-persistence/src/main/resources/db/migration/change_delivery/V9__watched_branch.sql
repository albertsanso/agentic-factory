create table change_delivery.watched_branch (
    repository text primary key,
    branch text not null,
    commit_id text,
    since timestamptz,
    last_passed text,
    broken_since text
);
