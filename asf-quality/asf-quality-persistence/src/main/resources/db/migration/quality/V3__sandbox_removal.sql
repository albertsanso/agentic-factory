-- Sandboxes of checks whose removal failed, to be tried again.
create table sandbox_removal (
    run_id  uuid        not null,
    attempt integer     not null,
    due_at  timestamptz not null,
    primary key (run_id, attempt)
);
