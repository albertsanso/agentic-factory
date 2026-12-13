-- Work from before this migration belongs to no repository.
alter table intent add column repository text not null default '';
alter table intent alter column repository drop default;
alter table work_item add column repository text not null default '';
alter table work_item alter column repository drop default;
