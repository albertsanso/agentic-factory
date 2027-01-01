import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { ApiProblem, put, remove } from '../api/client';
import { queries, useSend } from '../api/queries';
import type { Project, ProjectDraft, SetupProblem } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Problem } from '../components/Problem';
import ui from '../components/ui.module.css';
import { Moment } from '../components/values';
import { PageHeader } from '../shell/Page';
import { setsUpProjects, useSession } from '../shell/session';
import { Basics, Iterations, Merging, People, StepProblems, Template } from './ProjectFields';
import { type Entries, entriesOfDraft, isRecord, NOTHING, settingsOf, shown, type Step, unreadable } from './projectForm';
import { Settings } from './Projects';
import styles from './Projects.module.css';

const STEPS = ['Basics', 'Workflow template', 'Repositories and people', 'Iterations', 'Review'] as const;
/** What the API calls the first four. */
const API_STEPS: Step[] = ['basics', 'template', 'people', 'iterations'];
const SAVE_AFTER_MILLIS = 800;
const TRY_AGAIN_AFTER_MILLIS = 5_000;

/** Leads an operator to a project. What is entered is kept by the factory, so that it can go on in another browser. */
export function ProjectSetup() {
  const session = useSession();
  const [address] = useSearchParams();
  const key = address.get('draft') ?? '';
  if (!setsUpProjects(session)) {
    return (
      <>
        <PageHeader title="Set up a project" />
        <p className={ui.notice}>
          Operators set up projects, and you are signed in as {session.role}. Ask one of them, and tell them who should
          be a member.
        </p>
      </>
    );
  }
  return key === '' ? <Begin /> : <Continue key={key} projectKey={key} />;
}

/** The key names the draft too, so it comes first. */
function Begin() {
  const navigate = useNavigate();
  const projects = useQuery(queries.projects);
  const [key, setKey] = useState('');
  const [problem, setProblem] = useState<Error | null>(null);
  const [pending, setPending] = useState(false);
  const field = useRef<HTMLInputElement>(null);

  async function begin() {
    if (key.trim() === '') {
      setProblem(new Error('Give the project a key.'));
      field.current?.focus();
      return;
    }
    const chosen = key.trim();
    setPending(true);
    setProblem(null);
    try {
      // One that somebody has begun is gone on with, and not overwritten.
      if (projects.data?.setup?.drafts.includes(chosen) !== true) {
        await put(draftPath(chosen), { step: 0 });
      }
      await navigate(`/project-setup?draft=${encodeURIComponent(chosen)}`, { replace: true });
    } catch (e) {
      setProblem(e as Error);
      setPending(false);
      field.current?.focus();
    }
  }

  return (
    <>
      <PageHeader title="Set up a project" above={<Link to="/projects">Projects</Link>} />
      <form
        className={`${ui.card ?? ''} ${ui.form ?? ''}`}
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          void begin();
        }}
      >
        <div className={ui.field}>
          <label htmlFor="project-key">Key</label>
          <input
            id="project-key"
            ref={field}
            value={key}
            maxLength={40}
            autoComplete="off"
            spellCheck={false}
            aria-invalid={problem !== null}
            aria-describedby="project-key-hint"
            onChange={(event) => {
              setKey(event.target.value);
            }}
          />
          <span id="project-key-hint" className={ui.hint}>
            It names the project for good, in addresses and in the journal: lower-case letters, digits and hyphens, such
            as payments-core.
          </span>
        </div>
        <Problem error={problem} />
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={pending || projects.data === undefined}>
            Begin
          </button>
          <span className={ui.muted}>What you enter is kept. The project exists only once you confirm the review.</span>
        </div>
      </form>
    </>
  );
}

function draftPath(key: string): string {
  return `/project-drafts/${encodeURIComponent(key)}`;
}

function Continue({ projectKey }: { projectKey: string }) {
  const draft = useQuery(queries.projectDraft(projectKey));
  return (
    <Loaded query={draft}>
      {(data) =>
        data === null ? (
          <>
            <PageHeader title="There is no such setup" />
            <p>
              Somebody finished or discarded it. Go to the <Link to="/projects">projects</Link>.
            </p>
          </>
        ) : (
          <Steps draft={data} />
        )
      }
    </Loaded>
  );
}

function stepOf(content: unknown): number {
  const step = isRecord(content) ? content.step : 0;
  return typeof step === 'number' && Number.isInteger(step) && step >= 0 && step < STEPS.length ? step : 0;
}

function Steps({ draft }: { draft: ProjectDraft }) {
  const { key } = draft;
  const navigate = useNavigate();
  const [entries, setEntries] = useState<Entries>(() => ({ ...NOTHING, ...entriesOfDraft(draft.content) }));
  const [step, setStep] = useState(() => stepOf(draft.content));
  /** The steps that somebody wanted to leave: only then is it said what they lack. */
  const [tried, setTried] = useState<number[]>([]);
  const saving = useDraft(key, { ...entries, step });
  const heading = useRef<HTMLHeadingElement>(null);
  const shownStep = useRef(step);
  useEffect(() => {
    // The heading of the step says where one is now. Not when the page opens.
    if (shownStep.current !== step) {
      shownStep.current = step;
      heading.current?.focus();
    }
  }, [step]);
  const review = step === STEPS.length - 1;
  const settings = settingsOf(key, entries);
  const settled = useSettled(JSON.stringify(settings));
  const checks = useQuery({
    ...queries.projectChecks(JSON.parse(settled) as object),
    // Also in a step that somebody has just begun: the marks of the earlier ones follow from it. What the new one
    // lacks is not shown until they want to leave it.
    enabled: review || tried.length > 0,
    // While another check is on its way, the last one stays.
    placeholderData: (before) => before,
  });
  const current = settled === JSON.stringify(settings) && !checks.isPlaceholderData && checks.data !== undefined;
  const client = useQueryClient();
  const [checking, setChecking] = useState(false);
  const creation = useSend<object, Project>(
    () => '/projects',
    (settings) => settings,
    { once: true },
  );
  const problems: SetupProblem[] = [...unreadable(entries), ...(checks.data?.problems ?? [])];
  const at = (index: number) => problems.filter((problem) => problem.step === API_STEPS[index]);

  function change(changes: Partial<Entries>) {
    creation.forget();
    setEntries((before) => ({ ...before, ...changes }));
  }

  function go(to: number) {
    setTried((before) => [...before, step]);
    setStep(to);
  }

  async function next() {
    if (checking) {
      return;
    }
    setTried((before) => [...before, step]);
    setChecking(true);
    try {
      const found = await client.fetchQuery(queries.projectChecks(settings));
      if (![...unreadable(entries), ...found.problems].some((problem) => problem.step === API_STEPS[step])) {
        go(step + 1);
      }
    } catch {
      // The query of the page fails in the same way, and shows it.
    } finally {
      setChecking(false);
    }
  }

  const refused = creation.problem instanceof ApiProblem ? creation.problem.problems : [];
  const shownProblems = review ? [] : tried.includes(step) ? at(step) : [];
  return (
    <>
      <PageHeader
        title={`Set up ${key}`}
        above={<Link to="/projects">Projects</Link>}
        below={
          <span className={ui.muted}>
            Last changed by {draft.changedBy}, <Moment at={draft.changedAt} />
          </span>
        }
      >
        <Discard projectKey={key} stop={saving.stop} />
      </PageHeader>
      <nav aria-label="Steps of the setup">
        <ol className={styles.steps}>
          {STEPS.map((name, index) => (
            <li key={name}>
              <button
                type="button"
                className={styles.step}
                aria-current={index === step ? 'step' : undefined}
                onClick={() => {
                  go(index);
                }}
              >
                {index + 1}. {name}
                {tried.includes(index) && at(index).length > 0 && ' (incomplete)'}
              </button>
            </li>
          ))}
        </ol>
      </nav>
      <section className={`${ui.card ?? ''} ${ui.form ?? ''}`} aria-labelledby="setup-step">
        <h2 id="setup-step" ref={heading} tabIndex={-1}>
          Step {step + 1} of {STEPS.length}: {STEPS[step]}
        </h2>
        {step === 0 && <Basics entries={entries} change={change} />}
        {step === 1 && <Template entries={entries} change={change} />}
        {step === 2 && (
          <>
            <People entries={entries} change={change} />
            <Merging entries={entries} change={change} />
          </>
        )}
        {step === 3 && <Iterations entries={entries} change={change} />}
        {review && (
          <Review
            name={entries.name}
            entries={entries}
            problems={refused.length > 0 ? refused : problems}
            warnings={checks.data?.warnings ?? []}
            go={go}
          />
        )}
        <StepProblems
          problems={shownProblems}
          warnings={tried.includes(step) ? (checks.data?.warnings ?? []).filter((w) => w.step === API_STEPS[step]) : []}
        />
        <Problem error={checks.error} doing="The entries cannot be checked." />
        {refused.length === 0 && <Problem error={creation.problem} doing="The project was not created." />}
        <div className={ui.actions}>
          {step > 0 && (
            <button
              type="button"
              className={ui.button}
              onClick={() => {
                go(step - 1);
              }}
            >
              Back
            </button>
          )}
          {review ? (
            <button
              type="button"
              className={ui.primary}
              disabled={creation.pending || !current || problems.length > 0}
              onClick={() => {
                creation.send(settings, (project) => {
                  // The draft ended with the setup.
                  saving.stop();
                  void navigate(`/projects/${project.key}`, { replace: true });
                });
              }}
            >
              {creation.pending ? 'Creating…' : 'Create the project'}
            </button>
          ) : (
            // Not disabled while it asks: that would take the focus from whoever uses the keyboard.
            <button type="button" className={ui.primary} aria-disabled={checking} onClick={() => void next()}>
              Continue
            </button>
          )}
          <span className={ui.muted} role="status">
            {saving.problem === null && (saving.saved ? 'Your entries are kept.' : 'Keeping your entries…')}
          </span>
        </div>
        <Problem error={saving.problem} doing="Your last entries are not kept yet." />
      </section>
    </>
  );
}

/** The value once it has not changed for a moment, so that not every key asks the factory. */
function useSettled(value: string): string {
  const [settled, setSettled] = useState(value);
  useEffect(() => {
    const timer = setTimeout(() => {
      setSettled(value);
    }, 300);
    return () => {
      clearTimeout(timer);
    };
  }, [value]);
  return settled;
}

/** Keeps the entries at the factory a moment after they changed, one call at a time and always the latest ones. */
function useDraft(key: string, content: object) {
  const text = JSON.stringify(content);
  const kept = useRef(text);
  const latest = useRef(text);
  const busy = useRef(false);
  const stopped = useRef(false);
  const [saved, setSaved] = useState(true);
  const [problem, setProblem] = useState<Error | null>(null);
  const save = useRef(async () => {
    if (busy.current || stopped.current || kept.current === latest.current) {
      return;
    }
    busy.current = true;
    const sent = latest.current;
    try {
      await put(draftPath(key), JSON.parse(sent));
      kept.current = sent;
      setProblem(null);
    } catch (e) {
      setProblem(e as Error);
      setTimeout(() => void save.current(), TRY_AGAIN_AFTER_MILLIS);
      return;
    } finally {
      busy.current = false;
    }
    setSaved(kept.current === latest.current);
    // What was entered meanwhile.
    void save.current();
  });
  useEffect(() => {
    latest.current = text;
    if (kept.current === text) {
      setSaved(true);
      return undefined;
    }
    setSaved(false);
    const timer = setTimeout(() => void save.current(), SAVE_AFTER_MILLIS);
    return () => {
      clearTimeout(timer);
    };
  }, [text]);
  // Whoever leaves the page has not waited for the timer.
  useEffect(() => {
    const leave = save.current;
    return () => void leave();
  }, []);
  return {
    saved,
    problem,
    stop: () => {
      stopped.current = true;
    },
  };
}

function Discard({ projectKey, stop }: { projectKey: string; stop: () => void }) {
  const navigate = useNavigate();
  const [asked, setAsked] = useState(false);
  const [problem, setProblem] = useState<Error | null>(null);
  async function discard() {
    try {
      await remove(draftPath(projectKey));
    } catch (e) {
      setProblem(e as Error);
      return;
    }
    stop();
    await navigate('/projects', { replace: true });
  }
  return (
    <div className={ui.actions}>
      {asked ? (
        <>
          <button type="button" className={ui.danger} onClick={() => void discard()}>
            Discard all entries
          </button>
          <button
            type="button"
            className={ui.button}
            onClick={() => {
              setAsked(false);
            }}
          >
            Keep them
          </button>
        </>
      ) : (
        <button
          type="button"
          className={ui.button}
          onClick={() => {
            setAsked(true);
          }}
        >
          Discard this setup
        </button>
      )}
      <Problem error={problem} />
    </div>
  );
}

function Review({
  name,
  entries,
  problems,
  warnings,
  go,
}: {
  name: string;
  entries: Entries;
  problems: SetupProblem[];
  warnings: SetupProblem[];
  go: (step: number) => void;
}) {
  const wrong = API_STEPS.map((step, index) => ({
    index,
    problems: problems.filter((problem) => problem.step === step),
  })).filter((step) => step.problems.length > 0);
  return (
    <>
      {wrong.map((step) => (
        <div key={step.index} className={ui.stack}>
          <StepProblems problems={step.problems} />
          <div>
            <button
              type="button"
              className={ui.button}
              onClick={() => {
                go(step.index);
              }}
            >
              Go to step {step.index + 1}, {STEPS[step.index]}
            </button>
          </div>
        </div>
      ))}
      <StepProblems problems={[]} warnings={warnings} />
      <Card title={name.trim() === '' ? 'Without a name' : name}>
        <Settings settings={shown(entries)} />
      </Card>
      <p className={ui.notice}>
        New work of these repositories belongs to the project from now on. Work that exists stays in the default project,
        where everybody can read it.
      </p>
    </>
  );
}
