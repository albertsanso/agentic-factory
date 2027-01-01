import { useQuery } from '@tanstack/react-query';
import { useId, useState } from 'react';
import { Link, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries, requirementsOf, useSend } from '../api/queries';
import type { Requirement, RequirementVersion } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { Chip, Missing, Status } from '../components/Status';
import { reveal } from '../components/text';
import ui from '../components/ui.module.css';
import { OutsideLink, Untrusted, Words } from '../components/Untrusted';
import { Moment, plural } from '../components/values';
import { PageHeader } from '../shell/Page';
import { ProjectPath, RequirementList } from './Backlog';
import styles from './Requirements.module.css';

export function RequirementPage() {
  const { key = '', number = '' } = useParams();
  const requirement = useQuery(queries.requirement(key, number));
  if (requirement.data !== undefined) {
    return <Details key={`${key}/${number}`} project={key} requirement={requirement.data} />;
  }
  const unknown = requirement.error instanceof ApiProblem && [400, 404].includes(requirement.error.status);
  return (
    <>
      <PageHeader title={unknown ? 'There is no such requirement' : 'Requirement'} />
      {unknown ? (
        <p>
          Go to the <Link to="/projects">projects</Link>.
        </p>
      ) : requirement.error === null ? (
        <p role="status">Loading…</p>
      ) : (
        <Problem error={requirement.error} />
      )}
    </>
  );
}

function Details({ project, requirement }: { project: string; requirement: Requirement }) {
  const { summary, versions } = requirement;
  const latest = versions[versions.length - 1] as RequirementVersion;
  const epic = summary.level === 'epic';
  const path = `/projects/${project}/requirements/${String(summary.number)}`;
  const may = (action: string) => requirement.actions.includes(action);
  return (
    <>
      <PageHeader
        title={`${String(summary.number)}: ${reveal(summary.title)}`}
        name={
          <>
            {summary.number}: <Untrusted text={summary.title} />
          </>
        }
        above={<ProjectPath project={project}>{summary.number}</ProjectPath>}
        below={
          <div className={ui.chips}>
            <Status kind="requirement" value={summary.status} />
            <Status kind="level" value={summary.level} />
            <Chip>Version {summary.version}</Chip>
            {summary.repository !== null && <Chip>{summary.repository}</Chip>}
          </div>
        }
      >
        <div className={ui.actions}>
          {may('WRITE') && (
            <Link to={`${path}/change`} className={ui.button}>
              Write a new version
            </Link>
          )}
          {may('SPLIT') && (
            <Link to={`${path}/split`} className={ui.button}>
              Split into work items
            </Link>
          )}
          {may('START') && <Start project={project} requirement={requirement} />}
        </div>
      </PageHeader>
      {requirement.obstacle !== null && !epic && (
        <p className={ui.notice}>
          Its work cannot start: <Untrusted text={requirement.obstacle} />.
        </p>
      )}
      <div className={ui.columns}>
        <div className={ui.main}>
          <Card title="What the product must do">
            <Words text={latest.description} />
            <p className={ui.muted}>
              Version {latest.number} by {latest.author}, <Moment at={latest.writtenAt} />
            </p>
          </Card>
          <Card title="Acceptance criteria">
            <Criteria requirement={requirement} />
          </Card>
          {epic ? (
            <Card title="Features and stories">
              {requirement.children.length === 0 ? (
                <p>None yet. Write one with this epic: an epic itself gets no work.</p>
              ) : (
                <RequirementList project={project} requirements={requirement.children} />
              )}
            </Card>
          ) : (
            <Card title="Work items">
              <Pieces requirement={requirement} />
              <Work requirement={requirement} />
            </Card>
          )}
          {versions.length > 1 && (
            <Card title="Earlier versions">
              <ul className={ui.list}>
                {versions
                  .slice(0, -1)
                  .reverse()
                  .map((version) => (
                    <li key={version.number}>
                      <details>
                        <summary>
                          Version {version.number} by {version.author}, <Moment at={version.writtenAt} />
                        </summary>
                        <Earlier version={version} />
                      </details>
                    </li>
                  ))}
              </ul>
            </Card>
          )}
        </div>
        <div className={ui.side}>
          <Card title="Place in the backlog">
            <Place key={requirement.revision} project={project} requirement={requirement} />
          </Card>
          {requirement.dependencies.length > 0 && (
            <Card title="Waits for">
              <RequirementList project={project} requirements={requirement.dependencies} />
            </Card>
          )}
        </div>
      </div>
    </>
  );
}

function Start({ project, requirement }: { project: string; requirement: Requirement }) {
  const { number, version } = requirement.summary;
  const start = useSend<{ version: number }, Requirement>(
    () => `${requirementsOf(project)}/${String(number)}/start`,
    (body) => body,
    // It is started for good: a second click must not wait for the page to know.
    { once: true },
  );
  return (
    <>
      <button
        type="button"
        className={ui.primary}
        disabled={start.pending}
        onClick={() => {
          start.send({ version });
        }}
      >
        {start.pending ? 'Starting…' : `Start its ${plural(requirement.pieces.length, 'work item')}`}
      </button>
      <Problem error={start.problem} doing="Nothing was started." />
    </>
  );
}

function Criteria({ requirement }: { requirement: Requirement }) {
  if (requirement.criteria.length === 0) {
    return (
      <Missing
        why={requirement.summary.level === 'epic' ? 'None: those below it have their own.' : 'None yet: it cannot be started.'}
      />
    );
  }
  return (
    <>
      <ul className={ui.list}>
        {requirement.criteria.map((criterion) => (
          <li key={criterion.id} className={styles.criterion}>
            <span>
              <strong className={ui.code}>{criterion.id}</strong> <Untrusted text={criterion.text} />
            </span>
            {requirement.summary.level !== 'epic' && (
              <span className={ui.chips}>
                <Status kind="coverage" value={criterion.covered ? 'COVERED' : 'NOT_COVERED'} />
                {criterion.tests.length > 0 && (
                  <span className={ui.muted}>
                    <Untrusted text={criterion.tests.join(', ')} />
                  </span>
                )}
              </span>
            )}
          </li>
        ))}
      </ul>
      {requirement.summary.level !== 'epic' && (
        <p className={ui.muted}>
          A test counts because the Tester named it, in each work item that serves the criterion. Delivered means that
          the change was merged: deployments are not recorded.
        </p>
      )}
    </>
  );
}

/** What has no work item yet. The others are listed with their state. */
function Pieces({ requirement }: { requirement: Requirement }) {
  const waiting = requirement.pieces.filter(({ workItem }) => workItem === null);
  if (requirement.pieces.length === 0) {
    return requirement.work.length === 0 ? <p>There is nothing to start yet.</p> : null;
  }
  return waiting.length === 0 ? null : (
    <>
      <h3>Not started</h3>
      <ul className={ui.list}>
        {waiting.map(({ slice, version, waitsFor }) => (
          <li key={slice.id} className={styles.criterion}>
            <span>
              <strong className={ui.code}>{slice.id}</strong> <Untrusted text={slice.title} />
            </span>
            <span className={ui.muted}>
              Version {version}, for {slice.criteria.join(', ')}
              {waitsFor.length > 0 && `. Waits for ${waitsFor.join(', ')}`}
            </span>
          </li>
        ))}
      </ul>
      {requirement.summary.estimate === null && <Missing why="Nobody has split it, so it becomes one work item." />}
    </>
  );
}

function Work({ requirement }: { requirement: Requirement }) {
  if (requirement.work.length === 0) {
    return null;
  }
  return (
    <>
      <h3>Started</h3>
      <ul className={ui.list}>
        {requirement.work.map((work) => (
          <li key={work.id} className={styles.item}>
            <div className={styles.what}>
              <Link to={`/work-items/${work.id}`} className={styles.title}>
                <Untrusted text={work.title} />
              </Link>
              <p className={ui.muted}>
                {work.slice} of version {work.version}, for {work.criteria.join(', ')}
                {work.iteration !== null && `, in iteration ${String(work.iteration)}`}
                {requirement.deploymentsRecorded && work.status === 'DONE' && (
                  <>
                    {' · '}
                    {!work.inProduction ? (
                      'not in production'
                    ) : work.deployedIn === null ? (
                      'in production'
                    ) : (
                      <>in production with {work.deployedIn}</>
                    )}
                  </>
                )}
              </p>
            </div>
            <div className={ui.chips}>
              <Status kind="workItem" value={work.status} />
              {work.pullRequest !== null && (
                <OutsideLink url={work.pullRequest.url}>
                  Pull request {work.pullRequest.number === null ? '' : `#${String(work.pullRequest.number)}`}
                </OutsideLink>
              )}
            </div>
          </li>
        ))}
      </ul>
    </>
  );
}

function Earlier({ version }: { version: RequirementVersion }) {
  return (
    <div className={ui.stack}>
      <p>
        <Untrusted text={version.title} />
      </p>
      <Words text={version.description} />
      <ul className={ui.list}>
        {version.criteria.map((criterion) => (
          <li key={criterion.id}>
            <strong className={ui.code}>{criterion.id}</strong> <Untrusted text={criterion.text} />
          </li>
        ))}
      </ul>
    </div>
  );
}

/** Priority, owner and epic, which change without a new version. */
function Place({ project, requirement }: { project: string; requirement: Requirement }) {
  const { summary } = requirement;
  const id = useId();
  // As it was when the entries began: a later revision fills them again, as this is keyed by it.
  const [priority, setPriority] = useState(summary.priority === null ? '' : String(summary.priority));
  const [owner, setOwner] = useState(summary.owner);
  const [parent, setParent] = useState(summary.parent === null ? '' : String(summary.parent));
  const may = requirement.actions.includes('ARRANGE');
  const members = useQuery({ ...queries.project(project), enabled: may }).data?.members ?? [];
  const backlog = useQuery({ ...queries.requirements(project), enabled: may && summary.level !== 'epic' });
  const arrange = useSend<object, Requirement>(
    () => `${requirementsOf(project)}/${String(summary.number)}`,
    (body) => body,
    { method: 'PATCH' },
  );
  if (!may) {
    return (
      <p>
        {summary.priority === null ? <Missing why="No priority" /> : `Priority ${String(summary.priority)}`}, owned by{' '}
        {summary.owner}
        {summary.parent !== null && (
          <>
            , in <Link to={`/projects/${project}/requirements/${String(summary.parent)}`}>epic {summary.parent}</Link>
          </>
        )}
        .
      </p>
    );
  }
  const epics = (backlog.data?.requirements ?? []).filter(({ level }) => level === 'epic');
  const readable = /^\d*$/.test(priority.trim());
  return (
    <form
      className={ui.form}
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        if (readable) {
          arrange.send({
            revision: requirement.revision,
            priority: priority.trim() === '' ? null : Number(priority),
            owner: owner.trim(),
            ...(summary.level === 'epic' ? {} : { parent: parent === '' ? null : Number(parent) }),
          });
        }
      }}
    >
      <div className={ui.field}>
        <label htmlFor={`${id}-priority`}>Priority</label>
        <input
          id={`${id}-priority`}
          value={priority}
          inputMode="numeric"
          autoComplete="off"
          aria-invalid={!readable}
          aria-describedby={`${id}-priority-hint`}
          onChange={(event) => {
            setPriority(event.target.value);
          }}
        />
        <span id={`${id}-priority-hint`} className={readable ? ui.hint : ui.wrong}>
          {readable ? 'From 1, which comes first. Without one it is not proposed for an iteration.' : 'Enter a whole number.'}
        </span>
      </div>
      <div className={ui.field}>
        <label htmlFor={`${id}-owner`}>Owner</label>
        <input
          id={`${id}-owner`}
          value={owner}
          list={`${id}-members`}
          autoComplete="off"
          aria-describedby={`${id}-owner-hint`}
          onChange={(event) => {
            setOwner(event.target.value);
          }}
        />
        <datalist id={`${id}-members`}>
          {members.map((member) => (
            <option key={member} value={member} />
          ))}
        </datalist>
        <span id={`${id}-owner-hint`} className={ui.hint}>
          Approves the specifications of its work, and not the changes.
        </span>
      </div>
      {summary.level !== 'epic' && (
        <div className={ui.field}>
          <label htmlFor={`${id}-parent`}>Epic</label>
          <select
            id={`${id}-parent`}
            value={parent}
            onChange={(event) => {
              setParent(event.target.value);
            }}
          >
            <option value="">None</option>
            {parent !== '' && !epics.some(({ number }) => String(number) === parent) && (
              <option value={parent}>{parent}</option>
            )}
            {epics.map((epic) => (
              <option key={epic.number} value={epic.number}>
                {epic.number}: {reveal(epic.title)}
              </option>
            ))}
          </select>
        </div>
      )}
      <Problem error={arrange.problem} doing="Nothing was changed." />
      <div className={ui.actions}>
        <button type="submit" className={ui.button} disabled={arrange.pending}>
          {arrange.pending ? 'Saving…' : 'Save its place'}
        </button>
      </div>
    </form>
  );
}
