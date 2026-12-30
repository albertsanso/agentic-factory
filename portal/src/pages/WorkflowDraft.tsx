import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useId, useState } from 'react';
import { Link, useBlocker, useNavigate, useParams } from 'react-router';
import { queries, useSend } from '../api/queries';
import type { DraftCheck, DraftStage, WorkflowDraft } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Dialog } from '../components/Dialog';
import { Problem } from '../components/Problem';
import { Chip } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { Moment } from '../components/values';
import { PageHeader } from '../shell/Page';
import { useSession } from '../shell/session';
import projects from './Projects.module.css';
import { Checks } from './WorkflowChecks';
import { Publish } from './WorkflowPublish';
import { StageSettings } from './WorkflowStage';
import { ForReadersOfWorkflows, workflowAt } from './workflowWords';

export function WorkflowDraftPage() {
  return (
    <ForReadersOfWorkflows>
      <Draft />
    </ForReadersOfWorkflows>
  );
}

function Draft() {
  const name = useParams().name ?? '';
  const query = useQuery(queries.workflowDraft(name));
  return (
    <>
      <PageHeader title={`Draft of ${name}`} above={<Link to="/workflows">Workflows</Link>} />
      <Loaded query={query}>
        {(data) =>
          data === null ? (
            <p className={ui.notice}>There is no draft of {name}. Start one from a version of a workflow.</p>
          ) : (
            <Editor key={data.name} draft={data} />
          )
        }
      </Loaded>
    </>
  );
}

/** What the form holds: what the factory keeps of a draft, apart from who changed it. */
export type Entries = Pick<WorkflowDraft, 'title' | 'use' | 'stages' | 'feedbackTo' | 'iterations' | 'release' | 'projects'>;

function entriesOf({ title, use, stages, feedbackTo, iterations, release, projects: chosen }: WorkflowDraft): Entries {
  return { title, use, stages, feedbackTo, iterations, release, projects: chosen };
}

function Editor({ draft }: { draft: WorkflowDraft }) {
  const session = useSession();
  const operates = session.role === 'operator';
  const client = useQueryClient();
  const [saved, setSaved] = useState(() => ({ entries: entriesOf(draft), revision: draft.revision }));
  const [entries, setEntries] = useState(saved.entries);
  const [selected, setSelected] = useState(0);
  const [publishing, setPublishing] = useState(false);
  const [gone, setGone] = useState(false);
  const navigate = useNavigate();
  const check = useQuery(queries.workflowCheck(draft.name, saved.revision));
  const saving = useSend<Entries, { revision: number }>(
    () => `/workflow-drafts/${encodeURIComponent(draft.name)}`,
    (body) => ({ base: draft.base, revision: saved.revision, ...body }),
    { method: 'PUT' },
  );
  const deleting = useSend<object, undefined>(
    () => `/workflow-drafts/${encodeURIComponent(draft.name)}`,
    () => undefined,
    { method: 'DELETE' },
  );
  const changed = JSON.stringify(entries) !== JSON.stringify(saved.entries);

  const change = (next: Partial<Entries>) => {
    setEntries((current) => ({ ...current, ...next }));
  };
  const setStages = (stages: DraftStage[], select: number) => {
    change({ stages });
    setSelected(Math.max(0, Math.min(select, stages.length - 1)));
  };

  function save() {
    saving.send(entries, ({ revision }) => {
      setSaved({ entries, revision });
      void client.invalidateQueries({ queryKey: ['workflow-check', draft.name] });
    });
  }

  const current = entries.stages[selected];
  return (
    <>
      <Leaving when={() => changed && !gone} />
      <div className={ui.chips}>
        <Chip tone="purple">Unpublished changes</Chip>
        <span className={ui.muted}>
          Based on <Link to={workflowAt(draft.base)}>{draft.base}</Link>. Changed by {draft.changedBy}{' '}
          <Moment at={draft.changedAt} />. All operators work on this draft.
        </span>
      </div>
      <fieldset className={projects.group} disabled={!operates}>
        <legend className="visually-hidden">The draft</legend>
        <Card title="Stages">
          <StageList
            stages={entries.stages}
            selected={selected}
            problem={check.data?.problem ?? null}
            onSelect={setSelected}
            onChange={setStages}
          />
        </Card>
        {current !== undefined && (
          <Card title={`Stage ${String(selected + 1)}: ${current.id ?? 'without an ID'}`}>
            <StageSettings
              key={selected}
              stage={current}
              position={selected}
              stages={entries.stages}
              choices={draft.choices}
              demands={check.data?.demands ?? []}
              onChange={(next) => {
                change({ stages: entries.stages.map((stage, index) => (index === selected ? next : stage)) });
              }}
            />
          </Card>
        )}
        <Card title="Workflow">
          <WorkflowFields entries={entries} draft={draft} change={change} />
        </Card>
        <Card title="Projects to move">
          <ProjectChoices entries={entries} draft={draft} change={change} />
        </Card>
      </fieldset>
      {operates && (
        <div className={ui.stack}>
          <Problem error={saving.problem} doing="It was not saved." />
          <div className={ui.actions}>
            <button type="button" className={ui.primary} disabled={saving.pending || !changed} onClick={save}>
              {saving.pending ? 'Saving…' : 'Save'}
            </button>
            <button
              type="button"
              className={ui.button}
              disabled={changed || check.data?.publishable !== true}
              aria-describedby="publish-hint"
              onClick={() => {
                setPublishing(true);
              }}
            >
              Publish…
            </button>
            <button
              type="button"
              className={ui.danger}
              disabled={deleting.pending}
              onClick={() => {
                setGone(true);
                deleting.send({}, () => void navigate('/workflows'));
              }}
            >
              Delete the draft
            </button>
          </div>
          <p id="publish-hint" className={ui.muted}>
            {changed
              ? 'Save to check the draft again. Only a saved draft can be published.'
              : 'A draft that passes its checks can be published.'}
          </p>
          <Problem error={deleting.problem} doing="It was not deleted." />
        </div>
      )}
      <Card title="Definition as text">
        {draft.text === null ? (
          <p className={ui.muted}>The entries are not yet a definition.</p>
        ) : (
          <pre className={ui.definition}>{draft.text}</pre>
        )}
      </Card>
      {changed && <p className={ui.notice}>The checks below are those of the draft as it was saved last.</p>}
      <Loaded query={check}>{(data: DraftCheck) => <Checks check={data} />}</Loaded>
      {publishing && check.data !== undefined && (
        <Publish
          name={draft.name}
          revision={saved.revision}
          check={check.data}
          onClose={() => {
            setPublishing(false);
          }}
          onPublished={() => {
            setGone(true);
          }}
        />
      )}
    </>
  );
}

function StageList({
  stages,
  selected,
  problem,
  onSelect,
  onChange,
}: {
  stages: DraftStage[];
  selected: number;
  problem: DraftCheck['problem'];
  onSelect: (position: number) => void;
  onChange: (stages: DraftStage[], select: number) => void;
}) {
  const move = (from: number, to: number) => {
    const next = [...stages];
    next.splice(to, 0, ...next.splice(from, 1));
    onChange(next, to);
  };
  return (
    <div className={ui.stack}>
      <ol className={ui.list}>
        {stages.map((stage, index) => {
          const label = stage.id ?? `stage ${String(index + 1)}`;
          return (
            // A stage is its place here: two can have the same ID while they are edited.
            <li key={index}>
              <div className={ui.row}>
                <button
                  type="button"
                  className={ui.button}
                  aria-pressed={index === selected}
                  onClick={() => {
                    onSelect(index);
                  }}
                >
                  {index + 1}. {label}
                </button>
                <span className={ui.muted}>
                  {stage.agent ?? 'no agent'}
                  {stage.exit !== null && ` · checks: ${stage.exit.checks.join(', ') || 'none'}`}
                  {stage.gate !== null && ` · gate: ${Object.keys(stage.gate.approvers).join(', ') || 'nobody'}`}
                </span>
                <span className={ui.actions}>
                  <button
                    type="button"
                    className={ui.button}
                    disabled={index === 0}
                    aria-label={`Move ${label} up`}
                    onClick={() => {
                      move(index, index - 1);
                    }}
                  >
                    ↑
                  </button>
                  <button
                    type="button"
                    className={ui.button}
                    disabled={index === stages.length - 1}
                    aria-label={`Move ${label} down`}
                    onClick={() => {
                      move(index, index + 1);
                    }}
                  >
                    ↓
                  </button>
                  <button
                    type="button"
                    className={ui.danger}
                    aria-label={`Remove ${label}`}
                    onClick={() => {
                      onChange(
                        stages.filter((_, at) => at !== index),
                        index,
                      );
                    }}
                  >
                    Remove
                  </button>
                </span>
              </div>
              {problem?.stage !== null && problem?.stage !== undefined && problem.stage === stage.id && (
                <p role="alert" className={ui.problem}>
                  <Untrusted text={problem.message} />
                </p>
              )}
            </li>
          );
        })}
      </ol>
      <button
        type="button"
        className={ui.button}
        onClick={() => {
          onChange(
            [...stages, { id: null, agent: null, rework: null, gate: null, exit: null, maxParallel: null }],
            stages.length,
          );
        }}
      >
        Add a stage
      </button>
    </div>
  );
}

function WorkflowFields({
  entries,
  draft,
  change,
}: {
  entries: Entries;
  draft: WorkflowDraft;
  change: (next: Partial<Entries>) => void;
}) {
  const hint = useId();
  const ids = entries.stages.map((stage) => stage.id).filter((id): id is string => id !== null);
  const rules = entries.iterations;
  const release = entries.release;
  const roles = draft.choices.approverRoles;
  return (
    <div className={ui.form}>
      <label className={ui.field}>
        Title
        <input
          value={entries.title ?? ''}
          onChange={(event) => {
            change({ title: event.target.value === '' ? null : event.target.value });
          }}
        />
      </label>
      <label className={ui.field}>
        Use
        <textarea
          aria-describedby={hint}
          value={entries.use ?? ''}
          onChange={(event) => {
            change({ use: event.target.value === '' ? null : event.target.value });
          }}
        />
      </label>
      <span id={hint} className={ui.hint}>
        What the version is for, for those who choose it.
      </span>
      <label className={ui.field}>
        Stage for feedback of a pull request
        <select
          value={entries.feedbackTo ?? ''}
          onChange={(event) => {
            change({ feedbackTo: event.target.value === '' ? null : event.target.value });
          }}
        >
          <option value="">The first stage</option>
          {ids.map((id) => (
            <option key={id} value={id}>
              {id}
            </option>
          ))}
        </select>
      </label>
      <fieldset className={projects.group}>
        <legend>Iterations</legend>
        <label className={projects.choice}>
          <input
            type="checkbox"
            checked={rules !== null}
            onChange={(event) => {
              change({
                iterations: event.target.checked ? { required: false, scopeApprovers: [], changeApprovers: [], signature: false } : null,
              });
            }}
          />
          The workflow says something about iterations
        </label>
        {rules !== null && (
          <>
            <label className={projects.choice}>
              <input
                type="checkbox"
                checked={rules.required}
                onChange={(event) => {
                  change({ iterations: { ...rules, required: event.target.checked } });
                }}
              />
              Projects must work in iterations
            </label>
            <label className={projects.choice}>
              <input
                type="checkbox"
                checked={rules.signature}
                onChange={(event) => {
                  change({ iterations: { ...rules, signature: event.target.checked } });
                }}
              />
              Approvals of a scope are signed with the password
            </label>
            {(['scopeApprovers', 'changeApprovers'] as const).map((setting) => (
              <fieldset key={setting} className={projects.group}>
                <legend>{setting === 'scopeApprovers' ? 'Who approves a scope' : 'Who approves a change of it'}</legend>
                {roles.map((role) => (
                  <label key={role} className={projects.choice}>
                    <input
                      type="checkbox"
                      checked={rules[setting].includes(role)}
                      onChange={(event) => {
                        const others = rules[setting].filter((one) => one !== role);
                        change({
                          iterations: { ...rules, [setting]: event.target.checked ? [...others, role] : others },
                        });
                      }}
                    />
                    {role}
                  </label>
                ))}
              </fieldset>
            ))}
          </>
        )}
      </fieldset>
      <fieldset className={projects.group}>
        <legend>Releases</legend>
        <label className={projects.choice}>
          <input
            type="checkbox"
            checked={release !== null}
            onChange={(event) => {
              change({ release: event.target.checked ? { approvers: [], signature: false, auditPack: false } : null });
            }}
          />
          Projects sign off releases
        </label>
        {release !== null && (
          <>
            <label className={projects.choice}>
              <input
                type="checkbox"
                checked={release.signature}
                onChange={(event) => {
                  change({ release: { ...release, signature: event.target.checked } });
                }}
              />
              Approvals of a release are signed with the password
            </label>
            <label className={projects.choice}>
              <input
                type="checkbox"
                checked={release.auditPack}
                onChange={(event) => {
                  change({ release: { ...release, auditPack: event.target.checked } });
                }}
              />
              An audit pack is made of each release
            </label>
            <fieldset className={projects.group}>
              <legend>Who signs off a release</legend>
              {roles.map((role) => (
                <label key={role} className={projects.choice}>
                  <input
                    type="checkbox"
                    checked={release.approvers.includes(role)}
                    onChange={(event) => {
                      const others = release.approvers.filter((one) => one !== role);
                      change({
                        release: { ...release, approvers: event.target.checked ? [...others, role] : others },
                      });
                    }}
                  />
                  {role}
                </label>
              ))}
            </fieldset>
          </>
        )}
      </fieldset>
    </div>
  );
}

function ProjectChoices({
  entries,
  draft,
  change,
}: {
  entries: Entries;
  draft: WorkflowDraft;
  change: (next: Partial<Entries>) => void;
}) {
  if (draft.choices.projects.length === 0) {
    return <p className={ui.muted}>There is no project to move. The default project follows the files only.</p>;
  }
  return (
    <fieldset className={projects.group}>
      <legend>Projects that get this version when it is published</legend>
      {draft.choices.projects.map((project) => (
        <label key={project.key} className={projects.choice}>
          <input
            type="checkbox"
            checked={entries.projects.includes(project.key)}
            onChange={(event) => {
              const others = entries.projects.filter((key) => key !== project.key);
              change({ projects: event.target.checked ? [...others, project.key].sort() : others });
            }}
          />
          <span>
            {project.name} ({project.key}), now on {project.workflow}
          </span>
        </label>
      ))}
    </fieldset>
  );
}

function Leaving({ when }: { when: () => boolean }) {
  const blocker = useBlocker(({ currentLocation, nextLocation }) =>
    currentLocation.pathname !== nextLocation.pathname ? when() : false,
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
    <Dialog title="Leave without saving?" onClose={blocker.reset}>
      <div className={ui.stack}>
        <p>What you changed since the last save is lost when you leave.</p>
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
