-- Work can reach production without a release, and then has no version.
alter table work_management.work_item_production alter column version drop not null;
