-- A deployment to production is recorded also while no release holds its commit.
alter table change_delivery.deployment
    add column commit_sha text,
    alter column project drop not null,
    alter column number drop not null;

update change_delivery.deployment d
set commit_sha = range ->> 'head'
from change_delivery.release r, jsonb_array_elements(r.ranges) range
where r.project = d.project and r.number = d.number and range ->> 'repository' = d.repository;

-- What is known twice is kept once also without a release; the indexes of V14 hold for those with one.
create unique index deployment_unclaimed_platform
    on change_delivery.deployment (repository, platform_id) where project is null and platform_id is not null;
create unique index deployment_unclaimed_reported
    on change_delivery.deployment (repository, commit_sha, environment, deployed_at)
    where project is null and platform_id is null;

create index deployment_in_environment on change_delivery.deployment (repository, environment, deployed_at);
