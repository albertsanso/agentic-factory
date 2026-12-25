-- Where a version came from, and whether a second person agreed. Versions from folders, which are all those before this,
-- have no base and no names. "approval" is NOT_NEEDED, WAITING, APPROVED or DECLINED; the last two are final.
ALTER TABLE agent_execution.agent_version
    ADD COLUMN base_version   text,
    ADD COLUMN published_by   text,
    ADD COLUMN publish_reason text,
    ADD COLUMN approval       text NOT NULL DEFAULT 'NOT_NEEDED',
    ADD COLUMN decided_by     text,
    ADD COLUMN decided_at     timestamptz,
    ADD COLUMN decline_reason text;
