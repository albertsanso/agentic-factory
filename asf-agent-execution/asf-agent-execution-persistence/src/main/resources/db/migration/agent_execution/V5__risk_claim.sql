-- What a run claimed about the risk of the change; both are null or neither.
alter table run add column risk_tier int;
alter table run add column risk_reason text;
