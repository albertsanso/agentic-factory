-- The pull request that a work item reviews; null for one that changes something.
alter table work_item add column review_number integer;
alter table work_item add column review_url text;
