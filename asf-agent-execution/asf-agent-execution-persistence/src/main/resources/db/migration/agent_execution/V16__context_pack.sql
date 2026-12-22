-- What each attempt of a run was given about its repository: paths, sizes and hashes, never the content.
CREATE TABLE agent_execution.context_pack (
    run_id           uuid        NOT NULL,
    attempt          integer     NOT NULL,
    base_commit      text,
    estimated_tokens integer     NOT NULL,
    parts            text        NOT NULL,
    reason           text,
    recorded_at      timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (run_id, attempt)
);
