-- Tools of external MCP servers: what was seen of them, what people approved, and how the servers answered.
create table external_tool (
    server            text        not null,
    name              text        not null,
    seen_digest       text        not null,
    seen_at           timestamptz not null,
    approved_digest   text,
    approved_by       text,
    approved_at       timestamptz,
    approval_reason   text,
    withdrawn_by      text,
    withdrawn_at      timestamptz,
    withdrawal_reason text,
    primary key (server, name)
);

-- Insert-only. The content is the canonical JSON that the digest is made of, as bytes: PostgreSQL takes no
-- null character in text, and a server decides what it sends.
create table external_tool_definition (
    digest  text  primary key,
    content bytea not null
);

create table tool_server (
    name         text primary key,
    last_contact timestamptz,
    problem      text
);
