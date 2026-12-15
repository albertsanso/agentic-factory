-- One per run that succeeded. It does not change afterwards.
create table risk_assessment (
    run_id       uuid        primary key,
    work_item_id uuid        not null,
    assessed_at  timestamptz not null,
    -- The tier with its reasons and the files of the change, as JSON.
    risk         text        not null
);

create index risk_assessment_by_work_item on risk_assessment (work_item_id, assessed_at);
