-- How often the work returned to an earlier stage since the start, or since a person's retry or answer.
alter table work_item add column rework_rounds integer not null default 0;
