-- What was replaced by a placeholder before a model call left the factory; never the value. The call that sent a
-- conversation again reports the same place and kind, and the key keeps one row. No reference to run, as for
-- model_call.
create table model_redaction (
    run_id uuid not null,
    place  text not null,
    kind   text not null,
    primary key (run_id, place, kind)
);
