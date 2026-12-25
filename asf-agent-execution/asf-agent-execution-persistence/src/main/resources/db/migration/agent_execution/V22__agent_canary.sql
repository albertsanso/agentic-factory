-- Versions that get the new work of some repositories before their release. The limits are those that held at the start;
-- shares are percentages. What says how a canary ended, and the figures at its end, are null while it runs.
CREATE TABLE agent_execution.agent_canary (
    id                 uuid        PRIMARY KEY,
    role               text        NOT NULL,
    version            text        NOT NULL,
    repositories       text[]      NOT NULL,
    min_work_items     integer     NOT NULL,
    max_blocked        integer     NOT NULL,
    max_failed_runs    integer     NOT NULL,
    limit_usd          numeric     NOT NULL,
    started_by         text        NOT NULL,
    started_at         timestamptz NOT NULL,
    reason             text,
    evaluated          boolean     NOT NULL,
    status             text        NOT NULL,
    exceeded           text,
    work_items         integer,
    blocked_work_items integer,
    runs               integer,
    failed_runs        integer,
    cost_usd           numeric,
    ended_by           text,
    ended_at           timestamptz,
    end_reason         text,
    FOREIGN KEY (role, version) REFERENCES agent_execution.agent_version (role, version)
);

-- One at a time for a role, also of two that start at once.
CREATE UNIQUE INDEX agent_canary_running ON agent_execution.agent_canary (role) WHERE status = 'RUNNING';
CREATE INDEX agent_canary_by_role ON agent_execution.agent_canary (role, started_at);

-- The canary that gave a work item its version, null if it got the released one, and when the rework rounds of the work
-- item were used up with the role taking part.
ALTER TABLE agent_execution.agent_pin
    ADD COLUMN canary         uuid REFERENCES agent_execution.agent_canary (id),
    ADD COLUMN rounds_used_at timestamptz;

-- Whether a failed run ended with a question to people. Null for runs of a release that did not tell.
ALTER TABLE agent_execution.run ADD COLUMN question boolean;

CREATE INDEX agent_pin_by_canary ON agent_execution.agent_pin (canary) WHERE canary IS NOT NULL;
