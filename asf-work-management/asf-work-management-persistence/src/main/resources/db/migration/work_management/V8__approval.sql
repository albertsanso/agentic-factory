-- Kept while a work item that awaits approval is paused, so that resuming returns it to waiting.
alter table work_item add column awaiting_approval boolean not null default false;

-- ANSWER to a block, or REQUESTED_CHANGE by a reviewer, whose question is empty.
alter table work_item_clarification add column kind text not null default 'ANSWER';
