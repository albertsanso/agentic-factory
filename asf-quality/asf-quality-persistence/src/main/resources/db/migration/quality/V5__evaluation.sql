-- One evaluation of an agent version, with its suites and trials as JSON.
CREATE TABLE quality.evaluation (
    id         uuid        PRIMARY KEY,
    seq        bigserial   NOT NULL,
    role       text        NOT NULL,
    version    text        NOT NULL,
    status     text        NOT NULL,
    limit_usd  numeric     NOT NULL,
    requester  text        NOT NULL,
    reason     text,
    created_at timestamptz NOT NULL,
    ended_at   timestamptz,
    data       jsonb       NOT NULL
);
CREATE INDEX evaluation_by_role ON quality.evaluation (role, seq);
CREATE INDEX evaluation_running ON quality.evaluation (seq) WHERE status = 'RUNNING';
CREATE INDEX evaluation_by_trial ON quality.evaluation USING gin ((data -> 'trials') jsonb_path_ops);
