-- The stage to which feedback from the pull request returns. Null for definitions that name none, among them all
-- that were published before: their feedback returns to the first stage.
alter table project_workflow.workflow_definition add column feedback_to text;
