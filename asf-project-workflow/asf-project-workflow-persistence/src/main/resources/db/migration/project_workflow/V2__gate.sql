-- The stage to which requested changes return; null if the stage has no gate.
alter table workflow_stage add column gate_return_to text;

-- Each role that a gate asks, with the lowest tier from which it is required.
create table workflow_gate_approver (
    workflow_name    text    not null,
    workflow_version text    not null,
    position         integer not null,
    role             text    not null,
    tier             integer not null,
    primary key (workflow_name, workflow_version, position, role),
    foreign key (workflow_name, workflow_version, position)
        references workflow_stage (workflow_name, workflow_version, position)
        deferrable initially deferred
);
