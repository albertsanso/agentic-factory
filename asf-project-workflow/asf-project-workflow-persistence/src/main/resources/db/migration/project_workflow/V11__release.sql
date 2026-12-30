-- What a definition says about releases. All null if it says nothing: no version that was published before does.
ALTER TABLE project_workflow.workflow_definition ADD COLUMN release_approvers text[];
ALTER TABLE project_workflow.workflow_definition ADD COLUMN release_signature boolean;
ALTER TABLE project_workflow.workflow_definition ADD COLUMN release_audit_pack boolean;
