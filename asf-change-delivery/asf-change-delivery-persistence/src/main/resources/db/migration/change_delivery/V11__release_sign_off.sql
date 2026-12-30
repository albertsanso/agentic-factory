-- What was submitted for the sign-off, with the decisions about it, the oldest first.
alter table change_delivery.release add column submissions jsonb not null default '[]';
create index release_in_sign_off on change_delivery.release (created_at) where state = 'IN_SIGN_OFF';
