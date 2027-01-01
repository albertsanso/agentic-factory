-- Up to which tier the factory merges a project's pull requests by itself, and which share of those merges people
-- review afterwards, in percent. Both null where people merge everything.
alter table project_workflow.project
    add column automatic_merge_tier smallint,
    add column automatic_merge_share smallint,
    add constraint automatic_merge_complete
        check ((automatic_merge_tier is null) = (automatic_merge_share is null)),
    add constraint automatic_merge_limits
        check (automatic_merge_tier between 0 and 1 and automatic_merge_share between 1 and 100);
