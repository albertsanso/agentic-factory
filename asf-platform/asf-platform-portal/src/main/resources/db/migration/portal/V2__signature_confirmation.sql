-- Confirmations by password of a decision that a person is about to sign. Only the hash of the value, which counts
-- once, for one person, subject and content.
create table signature_confirmation (
    value_sha256 bytea       primary key,
    user_name    text        not null,
    subject      text        not null,
    digest       text        not null,
    ends_at      timestamptz not null
);

create index signature_confirmation_by_end on signature_confirmation (ends_at);
