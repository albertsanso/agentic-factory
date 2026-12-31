-- A commit of a release reached an environment. Rows are only added.
create table change_delivery.deployment (
    id uuid primary key,
    project text not null,
    number int not null,
    repository text not null,
    environment text not null,
    deployed_at timestamptz not null,
    url text,
    platform_id bigint,
    reported_by text
);

-- What is known twice is kept once: by the platform's ID, and a reported one by what it says.
create unique index deployment_platform
    on change_delivery.deployment (project, number, repository, platform_id) where platform_id is not null;
create unique index deployment_reported
    on change_delivery.deployment (project, number, repository, environment, deployed_at) where platform_id is null;
create index deployment_of_repository on change_delivery.deployment (repository) where platform_id is not null;
