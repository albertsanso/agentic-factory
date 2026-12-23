-- The versions of the policy about changes. Rows are only ever inserted.
create table policy_version (
    version      text        primary key,
    -- Rules, required approvals and examples, as JSON.
    content      text        not null,
    published_at timestamptz not null
);

-- Which version was made the active one, by whom and why. The one with the highest sequence is active.
create table policy_activation (
    -- Of two activations at once, one takes the number and the other is refused.
    sequence         int         primary key,
    version          text        not null references policy_version (version),
    -- Null for the first one, which the system makes.
    previous_version text        references policy_version (version),
    actor            text        not null,
    activated_at     timestamptz not null,
    reason           text        not null
);

create function refuse_change_of_policy() returns trigger language plpgsql as $$
begin
    raise exception 'Policy versions and their activations cannot be changed or deleted';
end;
$$;

create trigger policy_version_is_final
    before update or delete on policy_version
    for each row execute function refuse_change_of_policy();

create trigger policy_versions_are_kept
    before truncate on policy_version
    for each statement execute function refuse_change_of_policy();

create trigger policy_activation_is_final
    before update or delete on policy_activation
    for each row execute function refuse_change_of_policy();

create trigger policy_activations_are_kept
    before truncate on policy_activation
    for each statement execute function refuse_change_of_policy();

-- Both are null for an assessment from before policies had versions.
alter table risk_assessment add column policy_version text;
-- The approver roles that the policy requires at the tier, separated by commas; empty if none.
alter table risk_assessment add column required_roles text;
