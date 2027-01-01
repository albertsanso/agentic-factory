-- The check of one deployment to production against the telemetry. Its ID is that of the deployment.
create table operations.deployment_check (
    id uuid primary key,
    repository text not null,
    commit_sha text not null,
    deployed_at timestamptz not null,
    state text not null,
    signals jsonb not null,
    reason text,
    decided_at timestamptz
);

create index deployment_check_pending on operations.deployment_check (deployed_at) where state = 'PENDING';
create index deployment_check_of_repository on operations.deployment_check (repository, deployed_at);
