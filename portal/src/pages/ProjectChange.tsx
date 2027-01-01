import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries, useSend } from '../api/queries';
import type { Project } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Problem } from '../components/Problem';
import { Missing } from '../components/Status';
import { reveal } from '../components/text';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { PageHeader } from '../shell/Page';
import { setsUpProjects, useSession } from '../shell/session';
import { Basics, Iterations, Merging, People, StepProblems, Template } from './ProjectFields';
import { type Entries, entriesOf, settingsOf, shown, unreadable } from './projectForm';
import { described } from './Projects';
import styles from './Projects.module.css';

export function ProjectChange() {
  const key = useParams().key ?? '';
  const session = useSession();
  const project = useQuery(queries.project(key));
  /** Counts how often the form was filled with what is stored. */
  const [round, setRound] = useState(0);
  if (!setsUpProjects(session)) {
    return (
      <>
        <PageHeader title="Change a project" />
        <p className={ui.notice}>
          Operators change projects, and you are signed in as {session.role}. <Link to={`/projects/${key}`}>Read it</Link>
          .
        </p>
      </>
    );
  }
  return (
    <Loaded query={project}>
      {(data) => (
        <Form
          key={round}
          project={data}
          startAgain={() => {
            void project.refetch().then(() => {
              setRound(round + 1);
            });
          }}
        />
      )}
    </Loaded>
  );
}

function Form({ project, startAgain }: { project: Project; startAgain: () => void }) {
  // As it was when the form opened: the revision says so when it is saved, and a later one is refused.
  const [before] = useState(project);
  const [entries, setEntries] = useState<Entries>(() => entriesOf(project));
  const [reviewing, setReviewing] = useState(false);
  const navigate = useNavigate();
  const settings = settingsOf(before.key, entries, before.revision, before.automaticMerge !== null);
  const checks = useQuery({ ...queries.projectChecks(settings), enabled: reviewing });
  const saving = useSend<object, Project>(
    () => `/projects/${encodeURIComponent(before.key)}`,
    (changed) => changed,
    { method: 'PUT', once: true },
  );
  const usual = useQuery(queries.iterations(before.key));
  const problems = [...unreadable(entries), ...(checks.data?.problems ?? [])];
  const changes = differences(before, entries);
  const outdated = project.revision !== before.revision;

  function change(changed: Partial<Entries>) {
    saving.forget();
    setEntries((current) => ({ ...current, ...changed }));
  }

  const { problem } = saving;
  const refused = problem instanceof ApiProblem && problem.problems.length > 0;
  return (
    <>
      <PageHeader
        title={`Change ${reveal(before.name)}`}
        above={
          <>
            <Link to="/projects">Projects</Link> / <Link to={`/projects/${before.key}`}>{before.key}</Link>
          </>
        }
      />
      {outdated && !saving.pending && (
        <div className={ui.waiting} role="alert">
          <p>Somebody changed the project after you had opened this page. Your entries cannot be saved any more.</p>
          <p>
            <button type="button" className={ui.button} onClick={startAgain}>
              Discard my entries and load the project again
            </button>
          </p>
        </div>
      )}
      {reviewing ? (
        <Card title="What will change">
          <div className={ui.stack}>
            {changes.length === 0 ? <p>Nothing: the entries are those of the project.</p> : <Differences of={changes} />}
            <p className={ui.muted}>
              Work that has started keeps its workflow version. Members and approvers apply at once, also to approvals
              that wait. Another risk class, or a repository less, needs an operator with the approver role security.
            </p>
            <StepProblems
              problems={refused ? problem.problems : problems}
              warnings={checks.data?.warnings ?? []}
            />
            <Problem error={checks.error} doing="The entries cannot be checked." />
            {!refused && <Problem error={problem} doing="The project was not changed." />}
            <div className={ui.actions}>
              <button
                type="button"
                className={ui.button}
                onClick={() => {
                  setReviewing(false);
                }}
              >
                Back to the entries
              </button>
              <button
                type="button"
                className={ui.primary}
                disabled={
                  saving.pending || outdated || changes.length === 0 || checks.data === undefined || problems.length > 0
                }
                onClick={() => {
                  saving.send(settings, () => {
                    void navigate(`/projects/${before.key}`);
                  });
                }}
              >
                {saving.pending ? 'Saving…' : 'Save the change'}
              </button>
            </div>
          </div>
        </Card>
      ) : (
        <form
          className={ui.stack}
          noValidate
          onSubmit={(event) => {
            event.preventDefault();
            setReviewing(true);
          }}
        >
          <Card title="Basics">
            <div className={ui.form}>
              <Basics entries={entries} change={change} />
            </div>
          </Card>
          <Card title="Workflow template">
            <div className={ui.form}>
              <Template entries={entries} change={change} />
            </div>
          </Card>
          <Card title="Repositories and people">
            <div className={ui.form}>
              <People entries={entries} change={change} own={before.repositories} />
              <Merging entries={entries} change={change} />
            </div>
          </Card>
          <Card title="Iterations">
            <div className={ui.form}>
              <Iterations entries={entries} change={change} usualCost={usual.data?.usualCostUsd ?? null} />
            </div>
          </Card>
          <div className={ui.actions}>
            <button type="submit" className={ui.primary}>
              Review the change
            </button>
            <Link to={`/projects/${before.key}`} className={ui.button}>
              Cancel
            </Link>
          </div>
        </form>
      )}
    </>
  );
}

interface Difference {
  name: string;
  from: string;
  to: string;
}

function differences(before: Project, entries: Entries): Difference[] {
  const now = shown(entries);
  // Without what follows from the settings and is none itself.
  const stored = { ...before, required: undefined };
  const after = new Map(described(now).map(([name, value]) => [name, value]));
  return [
    { name: 'Name', from: before.name, to: entries.name },
    ...described(stored).map(([name, value]) => ({ name, from: value, to: after.get(name) ?? '' })),
  ].filter(({ from, to }) => from !== to);
}

function Differences({ of }: { of: Difference[] }) {
  return (
    <table className={styles.differences}>
      <thead>
        <tr>
          <th scope="col">Setting</th>
          <th scope="col">Now</th>
          <th scope="col">After</th>
        </tr>
      </thead>
      <tbody>
        {of.map(({ name, from, to }) => (
          <tr key={name}>
            <th scope="row">{name}</th>
            <td>{from === '' ? <Missing why="Not set" /> : <Untrusted text={from} />}</td>
            <td>{to === '' ? <Missing why="Not set" /> : <Untrusted text={to} />}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
