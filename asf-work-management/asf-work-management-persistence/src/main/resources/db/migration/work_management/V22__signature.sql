-- Whether an approval of a submitted scope, or of a change of one, must be a signature, and what the signature of a
-- decision says. Nothing that was submitted before needed one.
alter table work_management.iteration add column submitted_signature boolean not null default false;
alter table work_management.scope_change add column submitted_signature boolean not null default false;
alter table work_management.iteration_decision add column meaning text;
alter table work_management.scope_change_decision add column meaning text;
