-- Set from the opening of the pull request until feedback returns the work to the stages; kept in a pause, so that
-- resuming returns to review.
alter table work_item add column in_review boolean not null default false;
