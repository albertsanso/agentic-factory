import { useQuery } from '@tanstack/react-query';
import { Link, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries } from '../api/queries';
import type { RequirementSummary } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { projectName } from '../components/project';
import { Missing, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { plural } from '../components/values';
import { PageHeader } from '../shell/Page';
import styles from './Requirements.module.css';

/** The requirements of a project in their order. */
export function Backlog() {
  const key = useParams().key ?? '';
  const backlog = useQuery(queries.requirements(key));
  const unknown = backlog.error instanceof ApiProblem && backlog.error.status === 404;
  return (
    <>
      <PageHeader
        title={unknown ? 'There is no such project' : 'Backlog'}
        above={unknown ? undefined : <ProjectPath project={key} />}
      >
        {backlog.data?.writable === true && (
          <Link to={`/projects/${key}/requirements/new`} className={ui.primary}>
            Write a requirement
          </Link>
        )}
      </PageHeader>
      {backlog.data === undefined ? (
        backlog.error === null ? (
          <p role="status">Loading…</p>
        ) : unknown ? (
          <p>
            Go to the <Link to="/projects">projects</Link>.
          </p>
        ) : (
          <Problem error={backlog.error} />
        )
      ) : (
        <Card title="Requirements">
          {backlog.data.reason !== null ? (
            <p>{backlog.data.reason}.</p>
          ) : backlog.data.requirements.length === 0 ? (
            <p>Nobody has written a requirement yet.</p>
          ) : (
            <>
              <RequirementList project={key} requirements={backlog.data.requirements} />
              <p className={ui.muted}>By priority, from 1 on. Those without one come last.</p>
            </>
          )}
        </Card>
      )}
    </>
  );
}

export function ProjectPath({ project, children }: { project: string; children?: React.ReactNode }) {
  return (
    <>
      <Link to="/projects">Projects</Link> / <Link to={`/projects/${project}`}>{projectName(project)}</Link>
      {children !== undefined && (
        <>
          {' '}
          / <Link to={`/projects/${project}/backlog`}>Backlog</Link> / {children}
        </>
      )}
    </>
  );
}

export function RequirementList({ project, requirements }: { project: string; requirements: RequirementSummary[] }) {
  return (
    <ul className={ui.list}>
      {requirements.map((requirement) => (
        <li key={requirement.number} className={styles.item}>
          <div className={styles.what}>
            <Link to={`/projects/${project}/requirements/${String(requirement.number)}`} className={styles.title}>
              {requirement.number}: <Untrusted text={requirement.title} />
            </Link>
            <p className={ui.muted}>
              {requirement.priority === null ? 'No priority' : `Priority ${String(requirement.priority)}`}
              {' · '}
              {requirement.owner}
              {requirement.repository !== null && ` · ${requirement.repository}`}
              {requirement.parent !== null && ` · in epic ${String(requirement.parent)}`}
            </p>
          </div>
          <div className={ui.chips}>
            <Status kind="level" value={requirement.level} />
            <Status kind="requirement" value={requirement.status} />
            {requirement.level !== 'epic' && <Figures of={requirement} />}
          </div>
        </li>
      ))}
    </ul>
  );
}

function Figures({ of }: { of: RequirementSummary }) {
  return (
    <span className={ui.muted}>
      {of.criteria === 0 ? (
        <Missing why="No criteria yet" />
      ) : (
        `${String(of.covered)} of ${plural(of.criteria, 'criterion', 'criteria')} covered`
      )}
      {' · '}
      {of.estimate === null ? <Missing why="Not estimated: counts as one work item" /> : plural(of.estimate, 'work item')}
    </span>
  );
}
