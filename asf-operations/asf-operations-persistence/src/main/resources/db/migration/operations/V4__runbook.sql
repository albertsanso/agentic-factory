-- The published versions of runbooks, which never change, and who approved them.
create table operations.runbook (
    name text not null,
    version text not null,
    repository text not null,
    actions jsonb not null,
    approved_by text,
    approval_reason text,
    approved_at timestamptz,
    primary key (name, version)
);
