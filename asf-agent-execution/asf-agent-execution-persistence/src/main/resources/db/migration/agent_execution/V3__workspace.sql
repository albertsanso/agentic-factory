-- Runs from before this migration belong to no repository.
alter table run add column repository text not null default '';
alter table run alter column repository drop default;
alter table run add column token_hash text;
alter table run add column workspace_opened boolean not null default false;
alter table run add column base_commit text;
alter table run add column patch text;

create unique index run_by_token on run (token_hash);
