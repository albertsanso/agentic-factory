-- The campaign that a work item belongs to, and whether its brief takes the place of the specification.
-- Nullable, so that the previous release can insert.
alter table work_management.work_item
    add column campaign uuid,
    add column from_brief boolean;

create index work_item_campaign on work_management.work_item (campaign) where campaign is not null;
