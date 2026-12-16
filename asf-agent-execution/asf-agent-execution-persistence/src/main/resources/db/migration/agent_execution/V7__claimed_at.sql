-- When the current attempt was claimed, which its trace span starts at. Null for one claimed before this.
alter table run add column claimed_at timestamptz;
