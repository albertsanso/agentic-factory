-- One per work item: the guarantee of one branch and one pull request.
create table change_set (
    work_item_id uuid        primary key,
    run_id       uuid        not null,
    repository   text        not null,
    -- Null when the change was empty.
    base_commit  text,
    digest       text,
    branch       text        not null,
    commit_id    text,
    number       integer,
    url          text,
    status       text        not null,
    reason       text,
    created_at   timestamptz not null
);
