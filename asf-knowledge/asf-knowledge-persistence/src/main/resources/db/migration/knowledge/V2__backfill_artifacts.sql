-- Copies what runs and imports produced before artifacts existed into the artifact store, as the artifacts that
-- the control plane stores for new work: the output of each finished run as a 'legacy-report', and the patch of each
-- finished run and of each imported change as a 'change-set'. A report gets the shape of the 'report' type, and the
-- rounds of a stage are numbered in the order of their runs.
--
-- It skips what has an artifact already, so running it again adds nothing. Flyway runs it once when the schema
-- 'knowledge' is created, after the schema 'agent_execution' is up to date. Run it again, by hand, after an upgrade
-- that follows a rollback: the older release writes only the old columns.

-- The reports.
with source as (
    select md5(r.id::text || '/legacy-report')::uuid as id,
           r.work_item_id,
           r.stage,
           r.id as run_id,
           r.attempt,
           r.agent_role,
           r.status,
           jsonb_build_object('output', coalesce(r.output, ''), 'defectsFound', r.status = 'DEFECTS_FOUND')::text as content,
           r.requested_at as at
    from agent_execution.run r
    where r.status in ('SUCCEEDED', 'DEFECTS_FOUND')
      and not exists (
          select 1 from knowledge.artifact a where a.run_id = r.id and a.type in ('report', 'legacy-report'))
),
stored as (
    insert into knowledge.artifact_content (sha256, content)
    select distinct encode(sha256(convert_to(content, 'UTF8')), 'hex'), convert_to(content, 'UTF8')
    from source
    on conflict do nothing
)
insert into knowledge.artifact
    (id, work_item_id, stage, type, version, run_id, attempt, schema_version, sha256, size, attributes, created_at)
select s.id,
       s.work_item_id,
       s.stage,
       'legacy-report',
       coalesce((select max(b.version) from knowledge.artifact b
                 where b.work_item_id = s.work_item_id and b.stage = s.stage and b.type = 'legacy-report'), 0)
           + row_number() over (partition by s.work_item_id, s.stage order by s.at, s.run_id),
       s.run_id,
       s.attempt,
       '1.0.0',
       encode(sha256(convert_to(s.content, 'UTF8')), 'hex'),
       octet_length(convert_to(s.content, 'UTF8')),
       jsonb_build_object('agentRole', s.agent_role, 'defectsFound', (s.status = 'DEFECTS_FOUND')::text)::text,
       s.at
from source s
order by s.at, s.run_id
on conflict do nothing;

-- The change sets of runs and of imports from the branch of a pull request, which no run produced.
with source as (
    select md5(r.id::text || '/change-set')::uuid as id,
           r.work_item_id,
           r.stage,
           r.id as run_id,
           r.attempt,
           coalesce(r.base_commit, '') as base_commit,
           false as three_way,
           r.patch,
           r.requested_at as at
    from agent_execution.run r
    where r.status in ('SUCCEEDED', 'DEFECTS_FOUND')
      and r.patch is not null
      and not exists (select 1 from knowledge.artifact a where a.run_id = r.id and a.type = 'change-set')
    union all
    select i.import_id,
           i.work_item_id,
           'delivery',
           null::uuid,
           0,
           i.base_commit,
           i.three_way,
           i.patch,
           i.imported_at
    from agent_execution.imported_change i
    where not exists (select 1 from knowledge.artifact a where a.id = i.import_id)
),
rendered as (
    select s.*,
           jsonb_build_object('baseCommit', s.base_commit, 'patch', s.patch, 'threeWay', s.three_way)::text as content
    from source s
),
stored as (
    insert into knowledge.artifact_content (sha256, content)
    select distinct encode(sha256(convert_to(content, 'UTF8')), 'hex'), convert_to(content, 'UTF8')
    from rendered
    on conflict do nothing
)
insert into knowledge.artifact
    (id, work_item_id, stage, type, version, run_id, attempt, schema_version, sha256, size, attributes, created_at)
select s.id,
       s.work_item_id,
       s.stage,
       'change-set',
       coalesce((select max(b.version) from knowledge.artifact b
                 where b.work_item_id = s.work_item_id and b.stage = s.stage and b.type = 'change-set'), 0)
           + row_number() over (partition by s.work_item_id, s.stage order by s.at, s.id),
       s.run_id,
       s.attempt,
       '1.0.0',
       encode(sha256(convert_to(s.content, 'UTF8')), 'hex'),
       octet_length(convert_to(s.content, 'UTF8')),
       jsonb_build_object('baseCommit', s.base_commit, 'threeWay', s.three_way::text)::text,
       s.at
from rendered s
order by s.at, s.id
on conflict do nothing;
