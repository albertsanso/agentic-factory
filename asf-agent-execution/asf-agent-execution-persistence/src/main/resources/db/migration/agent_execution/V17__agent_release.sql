-- Which version of a role new work gets: the release with the highest sequence. Releases are only added, and the key
-- refuses the second of two that follow the same one.
CREATE TABLE agent_execution.agent_release (
    role        text        NOT NULL,
    sequence    integer     NOT NULL,
    version     text        NOT NULL,
    released_by text,
    released_at timestamptz NOT NULL,
    reason      text,
    evaluated   boolean     NOT NULL,
    PRIMARY KEY (role, sequence),
    FOREIGN KEY (role, version) REFERENCES agent_execution.agent_version (role, version)
);
