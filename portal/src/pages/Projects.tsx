import { useQuery } from '@tanstack/react-query';
import { Link, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries } from '../api/queries';
import type { IterationSettings, Project, Projects as Overview } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Problem } from '../components/Problem';
import { DEFAULT_PROJECT, rolesFromTiers } from '../components/project';
import { Chip, Missing } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { plural, usd } from '../components/values';
import { PageHeader } from '../shell/Page';
import { setsUpProjects, useSession } from '../shell/session';
import styles from './Projects.module.css';

export function Projects() {
  const operator = setsUpProjects(useSession());
  const projects = useQuery(queries.projects);
  return (
    <>
      <PageHeader title="Projects" above="Each keeps the work of one team apart, with its own people and limits">
        {operator && (
          <Link to="/project-setup" className={ui.primary}>
            Set up a project
          </Link>
        )}
      </PageHeader>
      <Card title={operator ? 'All projects' : 'Your projects'}>
        <Loaded query={projects}>{(data) => <ProjectList projects={data.projects} operator={operator} />}</Loaded>
        <p className={ui.muted}>
          Everything else is in the default project, which is open to everybody:{' '}
          <Link to={`/work-items?project=${DEFAULT_PROJECT}`}>its work items</Link>.
        </p>
      </Card>
      {projects.data?.setup != null && <LeftToSetUp setup={projects.data.setup} />}
    </>
  );
}

function ProjectList({ projects, operator }: { projects: Project[]; operator: boolean }) {
  if (projects.length === 0) {
    return <p>{operator ? 'Nobody has set up a project yet.' : 'You are a member of no project.'}</p>;
  }
  return (
    <ul className={ui.list}>
      {projects.map((project) => (
        <li key={project.key} className={ui.row}>
          <span>
            <Link to={`/projects/${project.key}`}>
              <strong>
                <Untrusted text={project.name} />
              </strong>
            </Link>
            <br />
            <span className={ui.muted}>
              {project.workflow} · {plural(project.repositories.length, 'repository', 'repositories')} ·{' '}
              {plural(project.members.length, 'member')}
            </span>
          </span>
          <span className={ui.chips}>
            <Chip>Risk class {project.riskClass}</Chip>
            {project.lacks.length > 0 && <Chip tone="amber">Lacks something</Chip>}
          </span>
        </li>
      ))}
    </ul>
  );
}

function LeftToSetUp({ setup }: { setup: NonNullable<Overview['setup']> }) {
  const without = setup.repositoriesWithoutProject;
  return (
    <>
      {setup.drafts.length > 0 && (
        <Card title="Setups that are not finished">
          <ul className={ui.list}>
            {setup.drafts.map((key) => (
              <li key={key}>
                <Link to={`/project-setup?draft=${key}`}>Go on with {key}</Link>
              </li>
            ))}
          </ul>
        </Card>
      )}
      <Card title="Repositories without a project">
        {without === null ? (
          <Missing why="They cannot be asked for at the moment." />
        ) : without.length === 0 ? (
          <p>Every repository belongs to a project.</p>
        ) : (
          <>
            <ul className={ui.list}>
              {without.map((repository) => (
                <li key={repository} className={ui.code}>
                  {repository}
                </li>
              ))}
            </ul>
            <p className={ui.muted}>New work of these is open to everybody, and stays in the default project.</p>
          </>
        )}
      </Card>
    </>
  );
}

export function ProjectPage() {
  const key = useParams().key ?? '';
  const project = useQuery(queries.project(key));
  const operator = setsUpProjects(useSession());
  if (project.data === undefined) {
    const unknown = project.error instanceof ApiProblem && project.error.status === 404;
    return (
      <>
        <PageHeader title={unknown ? 'There is no such project' : 'Project'} />
        {unknown ? (
          <p>
            Go to the <Link to="/projects">projects</Link>.
          </p>
        ) : project.error === null ? (
          <p role="status">Loading…</p>
        ) : (
          <Problem error={project.error} />
        )}
      </>
    );
  }
  const { data } = project;
  return (
    <>
      <PageHeader
        title={data.name}
        name={<Untrusted text={data.name} />}
        above={
          <>
            <Link to="/projects">Projects</Link> / <span className={ui.code}>{data.key}</span>
          </>
        }
        below={
          <div className={ui.chips}>
            <Chip>Risk class {data.riskClass}</Chip>
            <Chip>{data.workflow}</Chip>
          </div>
        }
      >
        <div className={ui.actions}>
          <Link to={`/work-items?project=${data.key}`} className={ui.button}>
            Work items
          </Link>
          <Link to={`/projects/${data.key}/backlog`} className={ui.button}>
            Backlog
          </Link>
          <Link to={`/projects/${data.key}/iterations`} className={ui.button}>
            Iterations
          </Link>
          <Link to={`/projects/${data.key}/releases`} className={ui.button}>
            Releases
          </Link>
          {operator && (
            <Link to={`/projects/${data.key}/change`} className={ui.button}>
              Change the project
            </Link>
          )}
        </div>
      </PageHeader>
      {(data.lacks.length > 0 || data.warnings.length > 0) && (
        <Card title="What the project lacks" waiting={data.lacks.length > 0}>
          <ul className={styles.problems}>
            {[...data.lacks, ...data.warnings].map(({ message }) => (
              <li key={message}>
                <Untrusted text={message} />
              </li>
            ))}
          </ul>
          <p className={ui.muted}>Work that needs what is missing waits until an operator changes the project.</p>
        </Card>
      )}
      {data.newerWorkflow !== null && (
        <p className={ui.notice}>
          There is a newer version of the workflow, {data.newerWorkflow}. The project keeps {data.workflow} until an
          operator chooses another one.
        </p>
      )}
      <Card title="Settings">
        <Settings settings={data} />
      </Card>
    </>
  );
}

/** The settings of a project, also of one that nobody has saved yet. */
export function Settings({
  settings,
}: {
  settings: Pick<
    Project,
    | 'riskClass'
    | 'workflow'
    | 'repositories'
    | 'members'
    | 'approvers'
    | 'approvals'
    | 'workItemBudgetUsd'
    | 'runBudgetUsd'
    | 'iterations'
    | 'automaticMerge'
  > & { required?: Record<string, number> };
}) {
  return (
    <dl className={styles.settings}>
      {described(settings).map(([name, value, none]) => (
        <div key={name}>
          <dt>{name}</dt>
          <dd>{value === '' ? <Missing why={none} /> : <Untrusted text={value} />}</dd>
        </div>
      ))}
    </dl>
  );
}

/** Each setting in words, with what to say in place of nothing. */
export function described(
  settings: Parameters<typeof Settings>[0]['settings'],
): [name: string, value: string, none: string][] {
  return [
    ['Risk class', settings.riskClass, 'None chosen'],
    ['Workflow', settings.workflow, 'None chosen'],
    ['Repositories', settings.repositories.join(', '), 'None: the project gets no new work'],
    ['Members', settings.members.join(', '), 'None: only operators and auditors see the work'],
    [
      'Approvers',
      Object.entries(settings.approvers)
        .filter(([, people]) => people.length > 0)
        .map(([role, people]) => `${role}: ${people.join(', ')}`)
        .join('; '),
      'None',
    ],
    ...(settings.required === undefined
      ? []
      : ([['A change needs', rolesFromTiers(settings.required), 'Nobody approves changes']] satisfies [
          string,
          string,
          string,
        ][])),
    ['Approvals that the project adds', rolesFromTiers(settings.approvals), 'None'],
    ['Budget of a work item', amount(settings.workItemBudgetUsd), 'The default of the factory'],
    ['Budget of a run', amount(settings.runBudgetUsd), 'The default of the factory'],
    ['Way to iterate', iterating(settings.iterations), 'Continuous flow'],
    [
      'Merges without a person',
      settings.automaticMerge === null
        ? ''
        : `Up to tier ${String(settings.automaticMerge.highestTier)}, ${String(settings.automaticMerge.reviewShare)} % reviewed afterwards`,
      'None: people merge everything',
    ],
  ];
}

/** Empty for continuous flow. */
function iterating(settings: IterationSettings): string {
  if (settings.mode !== 'timeboxed') {
    return '';
  }
  const figure = (value: number | null) => (value === null ? '?' : String(value));
  return (
    `Iterations of ${plural(settings.weeks ?? 0, 'week')} with ${figure(settings.reviewHours)} hours of review and ` +
    `$${figure(settings.agentBudgetUsd)} for agents; a work item takes ${figure(settings.reviewMinutesPerWorkItem)} minutes and ` +
    (settings.costPerWorkItemUsd === null ? 'its budget' : `$${String(settings.costPerWorkItemUsd)}`)
  );
}

function amount(budget: number | null): string {
  return budget === null ? '' : usd(budget);
}
