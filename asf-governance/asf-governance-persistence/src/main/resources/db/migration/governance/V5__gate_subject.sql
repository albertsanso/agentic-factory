-- What people decide about at a gate: CHANGE or SPECIFICATION. Every gate from before is about a change.
alter table governance.gate add column subject text not null default 'CHANGE';
