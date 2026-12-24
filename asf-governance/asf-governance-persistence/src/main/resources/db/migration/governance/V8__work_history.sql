-- For the figures about work: which work items ended in a period.
create index audit_entry_by_type on audit_entry (type, recorded_at);
