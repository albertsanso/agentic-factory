-- The report as it was when the iteration was closed. Nothing that happens later changes it.
alter table iteration add column report jsonb;
