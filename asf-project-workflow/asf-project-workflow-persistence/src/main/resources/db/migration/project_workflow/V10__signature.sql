-- Whether approvals of a gate, or of the scopes of iterations, count only as signatures. Null is no: no version
-- that was published before asks for one.
ALTER TABLE project_workflow.workflow_stage ADD COLUMN gate_signature boolean;
ALTER TABLE project_workflow.workflow_definition ADD COLUMN scope_signature boolean;
