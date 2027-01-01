-- One setting of the label on an issue, and the comments made for it.
create table issue_tracking.tracked_issue (
    label text primary key,
    repository text not null,
    number integer not null,
    account_login text not null,
    account_id bigint not null,
    labelled_at timestamptz not null,
    user_name text,
    status text not null,
    refusal text,
    queued boolean not null,
    work_item_id uuid,
    similar_work uuid[] not null,
    silenced boolean not null,
    finished boolean not null
);

-- An issue has one piece of open work.
create unique index tracked_issue_open on issue_tracking.tracked_issue (repository, number)
    where status in ('WAITING', 'STARTED');

create index tracked_issue_unfinished on issue_tracking.tracked_issue (label) where not finished;

create table issue_tracking.tracker_comment (
    id uuid primary key,
    label text not null references issue_tracking.tracked_issue (label),
    position integer not null,
    kind text not null,
    comment_key text not null,
    quoted text,
    external_id bigint,
    digest text,
    ignored_up_to bigint not null,
    edited boolean not null,
    answered boolean not null,
    failures integer not null,
    next_attempt timestamptz,
    unique (label, kind, comment_key)
);

-- When the factory first looked for a label of a repository: labels set before start nothing.
create table issue_tracking.first_look (
    repository text not null,
    label text not null,
    looked_at timestamptz not null,
    primary key (repository, label)
);
