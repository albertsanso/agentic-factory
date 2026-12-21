-- One checking of the exit criteria of a stage. The findings are in its check report, not here.
create table verification (
    id           uuid        primary key,
    work_item_id uuid        not null,
    run_id       uuid        not null,
    stage        text        not null,
    -- The criteria: the checks joined with commas, the severity and, if the stage asks, the coverage.
    checks       text        not null,
    fail_on      text        not null,
    min_coverage integer,
    requested_at timestamptz not null,
    status       text        not null,
    attempts     integer     not null,
    lease_until  timestamptz,
    not_before   timestamptz,
    artifact_id  uuid,
    reason       text,
    finished_at  timestamptz
);

create index verification_by_work_item on verification (work_item_id, requested_at);
create index verification_open on verification (requested_at) where status in ('PENDING', 'RUNNING');

-- Findings that a person accepted as false positives. Rows are only ever inserted.
create table accepted_finding (
    work_item_id uuid        not null,
    fingerprint  text        not null,
    actor        text        not null,
    reason       text        not null,
    accepted_at  timestamptz not null,
    primary key (work_item_id, fingerprint)
);
