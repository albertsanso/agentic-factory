-- What work that follows a definition ends with. Versions published before results could be named end with a change.
alter table project_workflow.workflow_definition add column result text not null default 'change';
