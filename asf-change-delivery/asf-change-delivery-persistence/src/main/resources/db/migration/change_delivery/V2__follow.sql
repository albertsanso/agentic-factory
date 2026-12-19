-- What the factory knows about a pull request after it opened: the branch as it last imported it, which feedback it
-- returned, and what it saw last. Rows from before this migration have none of it, and their pull requests are
-- followed from the first check on.
alter table change_set add column imported_head      text;
alter table change_set add column imported_base      text;
alter table change_set add column imported_conflict  boolean     not null default false;
alter table change_set add column last_review_id     bigint      not null default 0;
alter table change_set add column last_checks_head   text;
alter table change_set add column last_conflict_base text;
alter table change_set add column checked_at         timestamptz;
alter table change_set add column merge_commit       text;
alter table change_set add column round_at           timestamptz;

-- The authors and committers of the commits that people pushed, up to the imported head.
create table change_set_author (
    work_item_id uuid not null references change_set (work_item_id),
    author       text not null,
    primary key (work_item_id, author)
);

-- The commits that the factory pushed, which is how it tells them from the commits of people.
create table change_set_factory_commit (
    work_item_id uuid not null references change_set (work_item_id),
    commit_id    text not null,
    primary key (work_item_id, commit_id)
);

-- What was returned to the agents, oldest first. REVIEW, CHECKS and CONFLICT, comma separated.
create table feedback (
    work_item_id    uuid        not null references change_set (work_item_id),
    position        int         not null,
    feedback_id     uuid        not null,
    kinds           text        not null,
    returned_at     timestamptz not null,
    text            text        not null,
    counts_as_round boolean     not null,
    primary key (work_item_id, position)
);

-- A pull request that was opened before this release has no factory commit on record apart from the one it was
-- opened with.
insert into change_set_factory_commit (work_item_id, commit_id)
select work_item_id, commit_id from change_set where commit_id is not null;
