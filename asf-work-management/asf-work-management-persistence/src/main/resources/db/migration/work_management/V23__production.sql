-- When the work of a work item first reached production, in which release.
create table work_management.work_item_production (
    work_item_id uuid primary key,
    version text not null,
    deployed_at timestamptz not null
);

create index work_item_production_deployed on work_management.work_item_production (deployed_at);
