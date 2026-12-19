-- What each answered model call said, for the transcript of its attempt. Deleted a while after the work item ends.
-- No reference to model_call or run, as for model_call: an insert must not wait for a lock. The content is JSON as
-- bytes, because PostgreSQL stores neither text nor jsonb with a null character.
create table model_call_content (
    call_id      uuid        primary key,
    run_id       uuid        not null,
    work_item_id uuid        not null,
    attempt      int         not null,
    first_turn   int         not null,
    answered_at  timestamptz not null,
    sha256       text        not null,
    content      bytea       not null,
    omitted      text
);

create index model_call_content_by_run on model_call_content (run_id, attempt, first_turn, answered_at);
create index model_call_content_by_work_item on model_call_content (work_item_id);

-- When work items ended; the first time stays. It outlives the content, so that content which arrives late is
-- deleted by the next pass.
create table ended_work_item (
    work_item_id uuid        primary key,
    ended_at     timestamptz not null
);
