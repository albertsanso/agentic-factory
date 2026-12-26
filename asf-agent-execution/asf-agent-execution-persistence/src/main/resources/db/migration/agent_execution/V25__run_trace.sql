-- What the trace of a run needs and nothing stored yet. The times of each attempt; a row per claim, written in the
-- transaction of the run. claimed_at is null only for an attempt that was claimed before claims were timed.
create table run_attempt (
    run_id     uuid        not null,
    attempt    int         not null,
    claimed_at timestamptz,
    ended_at   timestamptz,
    primary key (run_id, attempt)
);

-- The attempt that made the call, and whether its answer was a summary that shortens the conversation. Both outlive
-- the content of the call. Null attempt: nothing says which one made it.
alter table model_call add column attempt int;
alter table model_call add column shortened boolean not null default false;

-- Only the latest attempt of an earlier run is known: the times of the ones before were overwritten.
insert into run_attempt (run_id, attempt, claimed_at, ended_at)
select id, attempt, claimed_at, ended_at from run where attempt > 0;

update model_call m set attempt = c.attempt from model_call_content c where c.call_id = m.id;
update model_call m set attempt = 1 from run r where r.id = m.run_id and r.attempt = 1 and m.attempt is null;

-- A summary ends its JSON with where it replaces the turns, and has no tool calls. No text in it can look the same,
-- as a quote inside a JSON string is escaped. convert_from fails on a null character, so the bytes are compared.
update model_call m set shortened = true
from model_call_content c
where c.call_id = m.id and c.omitted is null
  and position(convert_to('"replacesTurnsBefore":', 'UTF8') in
        substring(c.content from greatest(1, octet_length(c.content) - 60))) > 0;

-- Runs over all work are listed newest first, in pages keyed by both.
create index run_by_request on run (requested_at desc, id desc);
