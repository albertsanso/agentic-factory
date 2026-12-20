-- Sandboxes that no claim needs any more, until their removal succeeded and two minutes have passed since the claim
-- ended. A row is written in the transaction that ends a claim. A sweep takes the rows that are due, moves their due
-- time 30 seconds ahead, and removes the sandbox. No foreign key to run, for the same reason as model_call.
create table sandbox_removal (
    run_id      uuid        not null,
    attempt     int         not null,
    recorded_at timestamptz not null default now(),
    due_at      timestamptz not null,
    primary key (run_id, attempt)
);

create index sandbox_removal_by_due on sandbox_removal (due_at);
