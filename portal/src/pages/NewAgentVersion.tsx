import { useQuery } from '@tanstack/react-query';
import { Fragment, useEffect, useId, useRef, useState } from 'react';
import { Link, useBlocker, useNavigate, useParams, useSearchParams } from 'react-router';
import { agentOf, queries, useSend } from '../api/queries';
import type { AgentRole, AgentVersionCheck, AgentVersionDetails } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Dialog } from '../components/Dialog';
import { Problem } from '../components/Problem';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { PageHeader } from '../shell/Page';
import { ForReadersOfAgents } from './Agents';
import styles from './Agents.module.css';
import projects from './Projects.module.css';
import { VersionDifference } from './VersionDifference';

export function NewAgentVersion() {
  return (
    <ForReadersOfAgents>
      <New />
    </ForReadersOfAgents>
  );
}

function New() {
  const name = useParams().role ?? '';
  const [address] = useSearchParams();
  const role = useQuery(queries.agentRole(name));
  const from = address.get('from') ?? role.data?.released ?? '';
  const base = useQuery({ ...queries.agentVersion(name, from), enabled: from !== '' });
  return (
    <>
      <PageHeader
        title={`New version of ${name}`}
        above={
          <>
            <Link to="/agents">Agents</Link> / <Link to={`/agents/${name}`}>{name}</Link>
          </>
        }
        below={<p>Based on {from}. What the form does not show stays as it is there.</p>}
      />
      <Loaded query={role}>
        {(data) =>
          data.mayDecide ? (
            <Loaded query={base}>{(details) => <Form key={from} role={data} base={details} />}</Loaded>
          ) : (
            <p className={ui.notice}>Operators publish versions. You can read them.</p>
          )
        }
      </Loaded>
    </>
  );
}

/** What people type. Numbers stay text until they are sent. */
interface Entries {
  prompt: string;
  model: string;
  effort: string;
  tools: string[];
  calls: string;
  contextTokens: string;
}

/** The settings as the API names them, which is how it names a problem too. */
type Setting = keyof Entries | 'reason';

function entriesOf({ prompt, settings }: AgentVersionDetails): Entries {
  return {
    prompt,
    model: settings.model,
    effort: settings.effort,
    tools: settings.tools,
    calls: String(settings.calls),
    contextTokens: String(settings.contextTokens),
  };
}

const WHOLE = /^\d{1,9}$/;

/** What cannot even be sent as a number. The rules are those of the API. */
function unreadable(entries: Entries): Problems {
  const problems: Problems = {};
  if (!WHOLE.test(entries.calls.trim())) {
    problems.calls = 'Write a whole number.';
  }
  if (!WHOLE.test(entries.contextTokens.trim())) {
    problems.contextTokens = 'Write a whole number, or 0 for no context pack.';
  }
  return problems;
}

type Problems = Partial<Record<Setting | 'other', string>>;

const ORDER: Setting[] = ['prompt', 'model', 'effort', 'tools', 'calls', 'contextTokens', 'reason'];

function Form({ role, base }: { role: AgentRole; base: AgentVersionDetails }) {
  const [initial] = useState(() => entriesOf(base));
  const [entries, setEntries] = useState(initial);
  const [reason, setReason] = useState('');
  const [problems, setProblems] = useState<Problems>({});
  const [checked, setChecked] = useState<AgentVersionCheck | null>(null);
  const form = useRef<HTMLFormElement>(null);
  const published = useRef(false);
  const navigate = useNavigate();
  const checking = useSend<object, AgentVersionCheck>(
    () => '/agent-version-checks',
    (body) => body,
  );
  const publishing = useSend<object, AgentVersionDetails>(
    () => `${agentOf(role.role)}/versions`,
    (body) => body,
    { once: true },
  );
  const number = base.settings.version;
  const changed = JSON.stringify(entries) !== JSON.stringify(initial) || reason !== '';
  const settings = {
    base: number,
    prompt: entries.prompt,
    model: entries.model,
    effort: entries.effort,
    tools: entries.tools,
    calls: Number(entries.calls),
    contextTokens: Number(entries.contextTokens),
  };

  function change(next: Partial<Entries>) {
    setEntries((current) => ({ ...current, ...next }));
  }

  /** Shows each problem at its field, and moves the focus to the first. */
  function show(found: Problems) {
    setProblems(found);
    const first = ORDER.find((setting) => found[setting] !== undefined);
    if (first !== undefined) {
      form.current?.querySelector<HTMLElement>(`[name="${first}"]`)?.focus();
    }
  }

  function check() {
    const wrong = unreadable(entries);
    if (reason.trim() === '') {
      wrong.reason = 'Write why. It is recorded with your name.';
    }
    if (Object.keys(wrong).length > 0) {
      show(wrong);
      return;
    }
    setProblems({});
    checking.send({ role: role.role, ...settings }, (answer) => {
      if (answer.problems.length === 0) {
        setChecked(answer);
        return;
      }
      const found: Problems = {};
      for (const { setting, message } of answer.problems) {
        const at = ORDER.find((known) => known === setting) ?? 'other';
        found[at] = found[at] === undefined ? message : `${found[at]}. ${message}`;
      }
      show(found);
    });
  }

  return (
    <>
      <Leaving when={() => changed && !published.current} />
      {checked !== null ? (
        <Card title={`What will be published as ${checked.version}`}>
          <div className={ui.stack}>
            <VersionDifference
              from={{ ...base.settings, prompt: base.prompt }}
              to={{ ...base.settings, ...settings }}
              fromName={number}
              toName="the new version"
            />
            {checked.equalTo !== null && (
              <p className={ui.notice}>It is the same as {checked.equalTo}, so it cannot be published.</p>
            )}
            {checked.additionalTools.length > 0 && (
              <p className={ui.notice}>
                <strong>A second person must approve it</strong>, as no approved version of {role.role} had all of its
                tools. New: {checked.additionalTools.join(', ')}. Until another operator approves it, no run gets it, not
                even one of an evaluation.
              </p>
            )}
            <p>
              Publishing gives it no work: new work gets {role.released ?? 'what it gets now'} until somebody releases it or
              starts a canary, and work in progress keeps its version. It never changes afterwards. If somebody else
              publishes one first, it gets the next number.
            </p>
            <Problem error={publishing.problem} doing="It was not published." />
            <div className={ui.actions}>
              <button
                type="button"
                className={ui.button}
                onClick={() => {
                  publishing.forget();
                  setChecked(null);
                }}
              >
                Back to the entries
              </button>
              <button
                type="button"
                className={ui.primary}
                disabled={publishing.pending || checked.equalTo !== null}
                onClick={() => {
                  publishing.send({ ...settings, reason }, () => {
                    published.current = true;
                    void navigate(`/agents/${role.role}`);
                  });
                }}
              >
                {publishing.pending ? 'Publishing…' : 'Publish'}
              </button>
            </div>
          </div>
        </Card>
      ) : (
        <Card title="The new version">
          <form
            ref={form}
            className={ui.form}
            noValidate
            onSubmit={(event) => {
              event.preventDefault();
              check();
            }}
          >
            <Fields role={role} entries={entries} change={change} problems={problems} />
            <Field name="reason" label="Why" problem={problems.reason}>
              {(props) => (
                <textarea
                  {...props}
                  value={reason}
                  onChange={(event) => {
                    setReason(event.target.value);
                  }}
                />
              )}
            </Field>
            {problems.other !== undefined && (
              <p role="alert" className={ui.problem}>
                <Untrusted text={problems.other} />
              </p>
            )}
            <Problem error={checking.problem} doing="It could not be checked." />
            <div className={ui.actions}>
              <button type="submit" className={ui.primary} disabled={checking.pending}>
                {checking.pending ? 'Checking…' : 'Check the version'}
              </button>
              <Link to={`/agents/${role.role}`} className={ui.button}>
                Cancel
              </Link>
            </div>
          </form>
        </Card>
      )}
    </>
  );
}

function Fields({
  role,
  entries,
  change,
  problems,
}: {
  role: AgentRole;
  entries: Entries;
  change: (next: Partial<Entries>) => void;
  problems: Problems;
}) {
  const { models, efforts, tools, externalTools } = role.choices;
  const wrong = useId();
  return (
    <>
      <Field name="prompt" label="Prompt" problem={problems.prompt}>
        {(props) => (
          <textarea
            {...props}
            className={styles.prompt}
            spellCheck={false}
            value={entries.prompt}
            onChange={(event) => {
              change({ prompt: event.target.value });
            }}
          />
        )}
      </Field>
      <Field name="model" label="Model" problem={problems.model}>
        {(props) => (
          <select
            {...props}
            value={entries.model}
            onChange={(event) => {
              change({ model: event.target.value });
            }}
          >
            <Options values={models} current={entries.model} />
          </select>
        )}
      </Field>
      <Field name="effort" label="Effort" problem={problems.effort}>
        {(props) => (
          <select
            {...props}
            value={entries.effort}
            onChange={(event) => {
              change({ effort: event.target.value });
            }}
          >
            <Options values={efforts} current={entries.effort} />
          </select>
        )}
      </Field>
      <fieldset className={projects.group} aria-describedby={wrong}>
        <legend>Tools</legend>
        {tools.map((tool) => (
          <Fragment key={tool}>
            <label className={projects.choice}>
              <input
                type="checkbox"
                name="tools"
                checked={entries.tools.includes(tool)}
                aria-describedby={externalTools.some((one) => one.name === tool) ? `${wrong}-${tool}` : undefined}
                onChange={(event) => {
                  // In the order of the others, so that a tool that is taken away and given again changes nothing.
                  const chosen = new Set(entries.tools);
                  if (event.target.checked) {
                    chosen.add(tool);
                  } else {
                    chosen.delete(tool);
                  }
                  change({ tools: [...chosen] });
                }}
              />
              {tool}
            </label>
            {externalTools
              .filter((one) => one.name === tool)
              .map((one) => (
                <p key={one.name} id={`${wrong}-${tool}`} className={ui.muted}>
                  Tool of an external server.{' '}
                  {one.withheld !== null && (
                    <>
                      No run gets it now: <Untrusted text={one.withheld} />.{' '}
                    </>
                  )}
                  {one.description !== '' && (
                    <>
                      Its server says: “<Untrusted text={one.description} />”
                    </>
                  )}
                </p>
              ))}
          </Fragment>
        ))}
        <span id={wrong} className={ui.wrong} aria-live="polite">
          {problems.tools}
        </span>
      </fieldset>
      <Field name="calls" label="Tool calls that one attempt may make" problem={problems.calls}>
        {(props) => (
          <input
            {...props}
            inputMode="numeric"
            autoComplete="off"
            value={entries.calls}
            onChange={(event) => {
              change({ calls: event.target.value });
            }}
          />
        )}
      </Field>
      <Field
        name="contextTokens"
        label="Most tokens of the context pack"
        problem={problems.contextTokens}
        hint="What a run is given about its repository at its start. 0 for none."
      >
        {(props) => (
          <input
            {...props}
            inputMode="numeric"
            autoComplete="off"
            value={entries.contextTokens}
            onChange={(event) => {
              change({ contextTokens: event.target.value });
            }}
          />
        )}
      </Field>
    </>
  );
}

function Options({ values, current }: { values: string[]; current: string }) {
  return [...(values.includes(current) ? [] : [current]), ...values].map((value) => (
    <option key={value} value={value}>
      {value}
    </option>
  ));
}

interface FieldProps {
  id: string;
  name: string;
  'aria-invalid': boolean;
  'aria-describedby': string;
}

function Field({
  name,
  label,
  problem,
  hint,
  children,
}: {
  name: Setting;
  label: string;
  problem: string | undefined;
  hint?: string;
  children: (props: FieldProps) => React.ReactNode;
}) {
  const id = useId();
  return (
    <div className={ui.field}>
      <label htmlFor={id}>{label}</label>
      {children({
        id,
        name,
        'aria-invalid': problem !== undefined,
        'aria-describedby': `${id}-wrong${hint === undefined ? '' : ` ${id}-hint`}`,
      })}
      <span id={`${id}-wrong`} className={ui.wrong} aria-live="polite">
        {problem !== undefined && <Untrusted text={problem} />}
      </span>
      {hint !== undefined && (
        <span id={`${id}-hint`} className={ui.hint}>
          {hint}
        </span>
      )}
    </div>
  );
}

/** Asks before the page is left with entries that are nowhere else, inside the portal and by the browser. */
function Leaving({ when }: { when: () => boolean }) {
  const blocker = useBlocker(({ currentLocation, nextLocation }) =>
    currentLocation.pathname + currentLocation.search !== nextLocation.pathname + nextLocation.search ? when() : false,
  );
  useEffect(() => {
    const ask = (event: BeforeUnloadEvent) => {
      if (when()) {
        event.preventDefault();
      }
    };
    window.addEventListener('beforeunload', ask);
    return () => {
      window.removeEventListener('beforeunload', ask);
    };
  }, [when]);
  if (blocker.state !== 'blocked') {
    return null;
  }
  return (
    <Dialog title="Leave without publishing?" onClose={blocker.reset}>
      <div className={ui.stack}>
        <p>What you wrote is kept nowhere, and is lost when you leave.</p>
        <div className={ui.actions}>
          <button type="button" className={ui.primary} onClick={blocker.reset}>
            Stay here
          </button>
          <button type="button" className={ui.danger} onClick={blocker.proceed}>
            Leave and lose it
          </button>
        </div>
      </div>
    </Dialog>
  );
}
