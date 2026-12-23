-- The published suite versions of the agent evaluations, with the hash of their files. They are only added.
CREATE TABLE quality.suite_version (
    role         text        NOT NULL,
    suite        text        NOT NULL,
    version      text        NOT NULL,
    hash         text        NOT NULL,
    published_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (role, suite, version)
);
