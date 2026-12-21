-- The requests that tried to leave a sandbox through its proxy, as the proxy decided them. tool_call_id is null for
-- a request that no tool call is known to have caused. No references, for the same reason as tool_call. A request is
-- stored once, whichever way it arrives.
create table egress_request (
    id           uuid        primary key,
    run_id       uuid        not null,
    attempt      int         not null,
    sequence     bigint      not null,
    tool_call_id uuid,
    requested_at timestamptz not null,
    host         text        not null,
    port         int         not null,
    decision     text        not null,
    reason       text        not null,
    unique (run_id, attempt, sequence)
);

create index egress_request_by_tool_call on egress_request (tool_call_id) where tool_call_id is not null;
