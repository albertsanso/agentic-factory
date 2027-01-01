-- The issue of a tracker that asked for the work of an intent. No intent from before came from one.
alter table work_management.intent add column issue_url text;
alter table work_management.intent add column issue_number integer;
alter table work_management.intent add column issue_account text;
alter table work_management.intent add column issue_labelled_at timestamptz;
alter table work_management.intent add column issue_text text;
