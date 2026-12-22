-- The review of a pull request that people wrote, one per work item.
create table pull_request_review (
    work_item_id     uuid        primary key,
    -- The name in the configuration, and owner/name on the platform.
    repository       text        not null,
    github           text        not null,
    number           integer     not null,
    url              text        not null,
    state            text        not null,
    -- Null until the pull request is imported.
    head             text,
    merge_base       text,
    title            text,
    description      text,
    author           text,
    review_url       text,
    reason           text,
    created_at       timestamptz not null,
    first_finding_id integer     not null
);

-- One review of a pull request at a time, also for two requests at the same time.
create unique index pull_request_review_in_progress on pull_request_review (github, number)
    where state not in ('POSTED', 'WITHDRAWN');
create index pull_request_review_by_pull_request on pull_request_review (github, number, created_at);

-- What the previous posted review left open.
create table review_earlier_finding (
    work_item_id uuid    not null references pull_request_review (work_item_id),
    position     integer not null,
    finding_id   integer not null,
    agent_role   text    not null,
    severity     text    not null,
    category     text    not null,
    path         text    not null,
    line         integer not null,
    problem      text    not null,
    consequence  text    not null,
    state        text    not null,
    primary key (work_item_id, position)
);

-- What this review comes to.
create table review_finding (
    work_item_id uuid    not null references pull_request_review (work_item_id),
    position     integer not null,
    finding_id   integer not null,
    agent_role   text    not null,
    severity     text    not null,
    category     text    not null,
    path         text    not null,
    line         integer not null,
    problem      text    not null,
    consequence  text    not null,
    state        text    not null,
    primary key (work_item_id, position)
);
