import { useQuery } from '@tanstack/react-query';
import { useId, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries, requirementsOf, useSend } from '../api/queries';
import type { Criterion, Requirement, RequirementVersion } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Problem } from '../components/Problem';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { PageHeader } from '../shell/Page';
import { ProjectPath } from './Backlog';
import styles from './Requirements.module.css';

/** What people type of a version. Numbers stay text until they are sent. */
interface Entries {
  title: string;
  description: string;
  repository: string;
  dependsOn: string;
  criteria: (Criterion & { key: number })[];
}

const EMPTY: Entries = { title: '', description: '', repository: '', dependsOn: '', criteria: [] };

export function NewRequirement() {
  const key = useParams().key ?? '';
  const [level, setLevel] = useState('story');
  const id = useId();
  const navigate = useNavigate();
  const writing = useSend<object, Requirement>(
    () => requirementsOf(key),
    (body) => body,
    { once: true },
  );
  return (
    <>
      <PageHeader title="Write a requirement" above={<ProjectPath project={key}>New</ProjectPath>} />
      <Form
        project={key}
        epic={level === 'epic'}
        initial={EMPTY}
        problem={writing.problem}
        pending={writing.pending}
        button="Save the requirement"
        cancel={`/projects/${key}/backlog`}
        send={(content) => {
          writing.send({ level, ...content }, ({ summary }) => {
            void navigate(`/projects/${key}/requirements/${String(summary.number)}`);
          });
        }}
      >
        <div className={ui.field}>
          <label htmlFor={id}>Level</label>
          <select
            id={id}
            value={level}
            aria-describedby={`${id}-hint`}
            onChange={(event) => {
              setLevel(event.target.value);
            }}
          >
            <option value="epic">Epic</option>
            <option value="feature">Feature</option>
            <option value="story">Story</option>
          </select>
          <span id={`${id}-hint`} className={ui.hint}>
            An epic groups features and stories, for example when several repositories change. It gets no work itself.
          </span>
        </div>
      </Form>
    </>
  );
}

export function NewVersion() {
  const { key = '', number = '' } = useParams();
  const requirement = useQuery(queries.requirement(key, number));
  return <Loaded query={requirement}>{(data) => <Version project={key} requirement={data} />}</Loaded>;
}

function Version({ project, requirement }: { project: string; requirement: Requirement }) {
  // The version that the entries are based on. Another one meanwhile is refused when this is saved.
  const [before] = useState(() => requirement.versions[requirement.versions.length - 1] as RequirementVersion);
  const navigate = useNavigate();
  const { summary } = requirement;
  const page = `/projects/${project}/requirements/${String(summary.number)}`;
  const writing = useSend<object, Requirement>(
    () => `${requirementsOf(project)}/${String(summary.number)}/versions`,
    (body) => body,
    { method: 'POST', once: true },
  );
  const running = requirement.work.filter(({ live }) => live);
  return (
    <>
      <PageHeader
        title={`Write version ${String(before.number + 1)} of ${String(summary.number)}`}
        above={
          <ProjectPath project={project}>
            <Link to={page}>{summary.number}</Link>
          </ProjectPath>
        }
      />
      {!requirement.actions.includes('WRITE') && <p className={ui.notice}>You can read this requirement, and not change it.</p>}
      {running.length > 0 && (
        <Card title="Work that keeps its version" waiting>
          <p>These work items go on with the version that they started with, also after you save another one:</p>
          <ul className={ui.list}>
            {running.map((work) => (
              <li key={work.id}>
                <Link to={`/work-items/${work.id}`}>
                  <Untrusted text={work.title} />
                </Link>
                , version {work.version}, for {work.criteria.join(', ')}
              </li>
            ))}
          </ul>
        </Card>
      )}
      <Form
        project={project}
        epic={summary.level === 'epic'}
        initial={{
          title: before.title,
          description: before.description,
          repository: before.repository ?? '',
          dependsOn: before.dependsOn.join(', '),
          criteria: before.criteria.map((criterion, key) => ({ ...criterion, key })),
        }}
        problem={writing.problem}
        pending={writing.pending}
        button={`Save version ${String(before.number + 1)}`}
        cancel={page}
        send={(content) => {
          writing.send({ basedOn: before.number, ...content }, () => {
            void navigate(page);
          });
        }}
      />
    </>
  );
}

function Form({
  project,
  epic,
  initial,
  problem,
  pending,
  button,
  cancel,
  send,
  children,
}: {
  project: string;
  epic: boolean;
  initial: Entries;
  problem: Error | null;
  pending: boolean;
  button: string;
  cancel: string;
  send: (content: object) => void;
  children?: React.ReactNode;
}) {
  const id = useId();
  const [entries, setEntries] = useState(initial);
  const [missing, setMissing] = useState<'title' | 'dependsOn' | null>(null);
  const nextKey = useRef(initial.criteria.length);
  const title = useRef<HTMLInputElement>(null);
  const dependsOn = useRef<HTMLInputElement>(null);
  const repositories = useQuery(queries.project(project)).data?.repositories ?? [];
  const subject = problem instanceof ApiProblem ? problem.subject : null;

  function change(changed: Partial<Entries>) {
    setEntries((current) => ({ ...current, ...changed }));
  }

  function changeCriterion(key: number, changed: Partial<Criterion>) {
    change({ criteria: entries.criteria.map((entry) => (entry.key === key ? { ...entry, ...changed } : entry)) });
  }

  function submit() {
    const numbers = entries.dependsOn.split(',').map((part) => part.trim()).filter((part) => part !== '');
    if (entries.title.trim() === '') {
      setMissing('title');
      title.current?.focus();
    } else if (!epic && numbers.some((number) => !/^\d+$/.test(number))) {
      setMissing('dependsOn');
      dependsOn.current?.focus();
    } else {
      setMissing(null);
      send({
        title: entries.title,
        description: entries.description,
        repository: epic || entries.repository === '' ? null : entries.repository,
        dependsOn: epic ? [] : numbers.map(Number),
        criteria: entries.criteria.map(({ id: criterion, text }) => ({ id: criterion, text })),
      });
    }
  }

  return (
    <form
      className={`${ui.card ?? ''} ${ui.form ?? ''}`}
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        submit();
      }}
    >
      {children}
      <div className={ui.field}>
        <label htmlFor={`${id}-title`}>Title</label>
        <input
          id={`${id}-title`}
          ref={title}
          value={entries.title}
          maxLength={200}
          autoComplete="off"
          aria-invalid={missing === 'title' || subject === 'title'}
          aria-describedby={`${id}-title-missing`}
          onChange={(event) => {
            change({ title: event.target.value });
          }}
        />
        <span id={`${id}-title-missing`} className={ui.wrong} aria-live="polite">
          {missing === 'title' && 'Name what the product must do.'}
        </span>
      </div>
      <div className={ui.field}>
        <label htmlFor={`${id}-description`}>Description</label>
        <textarea
          id={`${id}-description`}
          value={entries.description}
          rows={6}
          aria-describedby={`${id}-description-hint`}
          onChange={(event) => {
            change({ description: event.target.value });
          }}
        />
        <span id={`${id}-description-hint`} className={ui.hint}>
          The agents get the whole text, so keep secrets out of it.
        </span>
      </div>
      {!epic && (
        <>
          <div className={ui.field}>
            <label htmlFor={`${id}-repository`}>Repository</label>
            <select
              id={`${id}-repository`}
              value={entries.repository}
              aria-invalid={subject === 'repository'}
              aria-describedby={`${id}-repository-hint`}
              onChange={(event) => {
                change({ repository: event.target.value });
              }}
            >
              <option value="">Not decided yet</option>
              {[...new Set([...repositories, ...(entries.repository === '' ? [] : [entries.repository])])].map((name) => (
                <option key={name}>{name}</option>
              ))}
            </select>
            <span id={`${id}-repository-hint`} className={ui.hint}>
              Work can start only once there is one.
            </span>
          </div>
          <div className={ui.field}>
            <label htmlFor={`${id}-depends`}>Depends on</label>
            <input
              id={`${id}-depends`}
              ref={dependsOn}
              value={entries.dependsOn}
              autoComplete="off"
              aria-invalid={missing === 'dependsOn' || subject === 'dependsOn'}
              aria-describedby={`${id}-depends-hint`}
              onChange={(event) => {
                change({ dependsOn: event.target.value });
              }}
            />
            <span id={`${id}-depends-hint`} className={missing === 'dependsOn' ? ui.wrong : ui.hint}>
              {missing === 'dependsOn'
                ? 'Enter only numbers of requirements, with commas between them.'
                : 'The numbers of requirements whose work must be done first, such as 3, 7.'}
            </span>
          </div>
        </>
      )}
      <fieldset className={styles.choices}>
        <legend>Acceptance criteria</legend>
        <p className={ui.muted}>
          Each describes one behaviour that a test can show. Keep the ID of one that stays the same, so that what covers
          it still counts.
        </p>
        {entries.criteria.map((criterion, index) => (
          <fieldset key={criterion.key} className={styles.entry}>
            <legend>Criterion {index + 1}</legend>
            <div className={`${ui.field ?? ''} ${styles.short ?? ''}`}>
              <label htmlFor={`${id}-id-${String(criterion.key)}`}>ID</label>
              <input
                id={`${id}-id-${String(criterion.key)}`}
                value={criterion.id}
                maxLength={20}
                autoComplete="off"
                aria-invalid={subject !== null && subject === criterion.id}
                onChange={(event) => {
                  changeCriterion(criterion.key, { id: event.target.value });
                }}
              />
            </div>
            <div className={ui.field}>
              <label htmlFor={`${id}-text-${String(criterion.key)}`}>What must be true</label>
              <textarea
                id={`${id}-text-${String(criterion.key)}`}
                value={criterion.text}
                rows={2}
                onChange={(event) => {
                  changeCriterion(criterion.key, { text: event.target.value });
                }}
              />
            </div>
            <div>
              <button
                type="button"
                className={ui.button}
                aria-label={`Remove criterion ${String(index + 1)}`}
                onClick={() => {
                  change({ criteria: entries.criteria.filter(({ key }) => key !== criterion.key) });
                }}
              >
                Remove
              </button>
            </div>
          </fieldset>
        ))}
        <div>
          <button
            type="button"
            className={ui.button}
            onClick={() => {
              const key = nextKey.current++;
              change({ criteria: [...entries.criteria, { key, id: unusedId(entries.criteria), text: '' }] });
            }}
          >
            Add a criterion
          </button>
        </div>
      </fieldset>
      <Problem error={problem} doing="Nothing was saved." />
      <div className={ui.actions}>
        <button type="submit" className={ui.primary} disabled={pending}>
          {pending ? 'Saving…' : button}
        </button>
        <Link to={cancel} className={ui.button}>
          Cancel
        </Link>
      </div>
    </form>
  );
}

/** The next free one after the highest, so that an ID that was removed does not come back with another meaning. */
export function unusedId(criteria: { id: string }[], prefix = 'AC-'): string {
  const numbers = criteria
    .map(({ id }) => (id.startsWith(prefix) ? Number(id.slice(prefix.length)) : 0))
    .filter((number) => Number.isInteger(number));
  return `${prefix}${String(Math.max(0, ...numbers) + 1)}`;
}
