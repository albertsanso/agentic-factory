import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { getIfAny, sendAndRead } from '../api/client';
import { queries, useSend } from '../api/queries';
import type { WorkflowDraft, WorkflowVersion, WorkflowVersionSummary } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Dialog } from '../components/Dialog';
import { Problem } from '../components/Problem';
import { Chip, Missing } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted, Words } from '../components/Untrusted';
import { Moment } from '../components/values';
import { PageHeader } from '../shell/Page';
import { useSession } from '../shell/session';
import { Changes, ForReadersOfWorkflows, Lines, workflowAt } from './workflowWords';

export function Workflows() {
  return (
    <ForReadersOfWorkflows>
      <All />
    </ForReadersOfWorkflows>
  );
}

function All() {
  const versions = useQuery(queries.workflowVersions);
  const drafts = useQuery(queries.workflowDrafts);
  return (
    <>
      <PageHeader title="Workflows" above="The stages that work goes through, and the changes to them" />
      <Card title="Drafts">
        <Loaded query={drafts}>
          {(data) =>
            data.drafts.length === 0 ? (
              <p className={ui.muted}>Nobody is editing a workflow.</p>
            ) : (
              <ul className={ui.list}>
                {data.drafts.map((draft) => (
                  <li key={draft.name}>
                    <div className={ui.row}>
                      <Link to={`/workflows/${encodeURIComponent(draft.name)}/draft`}>{draft.name}</Link>
                      <span className={ui.muted}>
                        based on {draft.base}, changed by {draft.changedBy} <Moment at={draft.changedAt} />
                      </span>
                    </div>
                    <Chip tone="purple">Unpublished changes</Chip>
                  </li>
                ))}
              </ul>
            )
          }
        </Loaded>
      </Card>
      <Loaded query={versions}>{(data) => <ByWorkflow versions={data.versions} />}</Loaded>
    </>
  );
}

function ByWorkflow({ versions }: { versions: WorkflowVersionSummary[] }) {
  const names = [...new Set(versions.map((version) => version.workflow))];
  return names.map((name) => (
    <Card key={name} title={name}>
      <ul className={ui.list}>
        {versions
          .filter((version) => version.workflow === name)
          .map((version) => (
            <li key={version.version}>
              <div className={ui.row}>
                <Link to={workflowAt(`${name}@${version.version}`)}>
                  {name}@{version.version}
                </Link>
                <div className={ui.chips}>
                  <Chip>{version.origin === 'portal' ? 'From the portal' : 'From a file'}</Chip>
                  {version.retired && <Chip tone="red">Retired</Chip>}
                  {!version.retired && !version.choosable && <Chip>No project can choose it</Chip>}
                </div>
              </div>
              {version.title !== null && (
                <p>
                  <Untrusted text={version.title} />
                </p>
              )}
              <p className={ui.muted}>
                {version.projects.length === 0 ? 'No project follows it' : `Followed by ${version.projects.join(', ')}`}
              </p>
            </li>
          ))}
      </ul>
    </Card>
  ));
}

export function WorkflowVersionPage() {
  return (
    <ForReadersOfWorkflows>
      <One />
    </ForReadersOfWorkflows>
  );
}

function One() {
  const { name = '', version = '' } = useParams();
  const query = useQuery(queries.workflowVersion(name, version));
  return (
    <>
      <PageHeader title={`${name}@${version}`} above={<Link to="/workflows">Workflows</Link>} />
      <Loaded query={query}>{(data) => <Version data={data} />}</Loaded>
    </>
  );
}

function Version({ data }: { data: WorkflowVersion }) {
  const session = useSession();
  const operates = session.role === 'operator';
  const publication = data.publication;
  return (
    <>
      <div className={ui.chips}>
        <Chip>{data.origin === 'portal' ? 'From the portal' : 'From a file'}</Chip>
        {publication?.retiredBy != null && <Chip tone="red">Retired</Chip>}
      </div>
      {data.title !== null && (
        <p>
          <strong>
            <Untrusted text={data.title} />
          </strong>
          {data.use !== null && (
            <>
              : <Untrusted text={data.use} />
            </>
          )}
        </p>
      )}
      {data.refusal !== null && (
        <p className={ui.notice}>
          No project can choose it: <Untrusted text={data.refusal} />.
        </p>
      )}
      <p>
        {data.projects.length === 0 ? 'No project follows it.' : `Followed by ${data.projects.join(', ')}.`}
        {data.waiting.length > 0 && ` Waits for ${data.waiting.join(', ')} until their iteration is closed.`}
      </p>
      {operates && <Actions data={data} />}
      {publication !== null && (
        <Card title="Publication">
          <p>
            Based on <Link to={workflowAt(publication.base)}>{publication.base}</Link>, published by{' '}
            {publication.publishedBy} <Moment at={publication.publishedAt} />.
          </p>
          <Words text={publication.reason} />
          {publication.lessControl.length > 0 && <Lines lines={publication.lessControl} />}
          <Changes changes={publication.changes} />
          {publication.retiredBy !== null && (
            <>
              <p>
                Retired by {publication.retiredBy}
                {publication.retiredAt !== null && (
                  <>
                    {' '}
                    <Moment at={publication.retiredAt} />
                  </>
                )}
                .
              </p>
              {publication.retireReason === null ? (
                <Missing why="No reason was given" />
              ) : (
                <Words text={publication.retireReason} />
              )}
            </>
          )}
        </Card>
      )}
      <Card title="Definition">
        <pre className={ui.definition}>{data.text}</pre>
      </Card>
    </>
  );
}

/** A new draft starts as a copy of this version. */
function Actions({ data }: { data: WorkflowVersion }) {
  const [dialog, setDialog] = useState<'new' | 'retire' | null>(null);
  const [problem, setProblem] = useState<Error | null>(null);
  const [starting, setStarting] = useState(false);
  const navigate = useNavigate();
  const full = `${data.workflow}@${data.version}`;

  /** Never over a draft that somebody else is writing: that one is opened. */
  async function start(name: string) {
    setStarting(true);
    setProblem(null);
    const path = `/workflow-drafts/${encodeURIComponent(name)}`;
    try {
      if ((await getIfAny<WorkflowDraft>(path)) === null) {
        await sendAndRead('PUT', path, {
          base: full,
          title: data.title,
          use: data.use,
          stages: data.stages,
          feedbackTo: data.feedbackTo,
          iterations: data.iterations,
          release: data.release,
          projects: [],
          revision: 0,
        });
      }
      await navigate(`/workflows/${encodeURIComponent(name)}/draft`);
    } catch (e) {
      setProblem(e as Error);
      setStarting(false);
    }
  }

  return (
    <div className={ui.stack}>
      <div className={ui.actions}>
        <button type="button" className={ui.primary} disabled={starting} onClick={() => void start(data.workflow)}>
          New version from this
        </button>
        <button
          type="button"
          className={ui.button}
          onClick={() => {
            setDialog('new');
          }}
        >
          New workflow from this
        </button>
        {data.publication !== null && data.publication.retiredBy === null && (
          <button
            type="button"
            className={ui.danger}
            onClick={() => {
              setDialog('retire');
            }}
          >
            Retire
          </button>
        )}
      </div>
      <Problem error={problem} doing="No draft was started." />
      {dialog === 'new' && (
        <NameDialog
          onClose={() => {
            setDialog(null);
          }}
          onName={(name) => {
            setDialog(null);
            void start(name);
          }}
        />
      )}
      {dialog === 'retire' && (
        <RetireDialog
          data={data}
          onClose={() => {
            setDialog(null);
          }}
        />
      )}
    </div>
  );
}

function NameDialog({ onClose, onName }: { onClose: () => void; onName: (name: string) => void }) {
  const [name, setName] = useState('');
  return (
    <Dialog title="A workflow of its own" onClose={onClose}>
      <form
        className={ui.form}
        onSubmit={(event) => {
          event.preventDefault();
          if (name.trim() !== '') {
            onName(name.trim());
          }
        }}
      >
        <label className={ui.field}>
          Name
          <input
            value={name}
            autoComplete="off"
            aria-describedby="workflow-name-hint"
            onChange={(event) => {
              setName(event.target.value);
            }}
          />
        </label>
        <span id="workflow-name-hint" className={ui.hint}>
          Lower-case words with hyphens, such as team-flow. It starts as a copy.
        </span>
        <div className={ui.actions}>
          <button type="submit" className={ui.primary}>
            Start the draft
          </button>
          <button type="button" className={ui.button} onClick={onClose}>
            Cancel
          </button>
        </div>
      </form>
    </Dialog>
  );
}

function RetireDialog({ data, onClose }: { data: WorkflowVersion; onClose: () => void }) {
  const [reason, setReason] = useState('');
  const retiring = useSend<object, WorkflowVersion>(
    () => `/workflow-versions/${encodeURIComponent(data.workflow)}/${encodeURIComponent(data.version)}/retire`,
    (body) => body,
  );
  return (
    <Dialog title={`Retire ${data.workflow}@${data.version}?`} onClose={onClose}>
      <form
        className={ui.form}
        onSubmit={(event) => {
          event.preventDefault();
          retiring.send({ reason }, onClose);
        }}
      >
        <p>
          No project can choose it any more.
          {data.projects.length > 0 && ` ${data.projects.join(', ')} keep it, as does work that has started.`}
          {data.waiting.length > 0 && ` It no longer waits for ${data.waiting.join(', ')}.`}
        </p>
        <label className={ui.field}>
          Why
          <textarea
            value={reason}
            required
            onChange={(event) => {
              setReason(event.target.value);
            }}
          />
        </label>
        <Problem error={retiring.problem} doing="It was not retired." />
        <div className={ui.actions}>
          <button type="submit" className={ui.danger} disabled={retiring.pending}>
            {retiring.pending ? 'Retiring…' : 'Retire'}
          </button>
          <button type="button" className={ui.button} onClick={onClose}>
            Cancel
          </button>
        </div>
      </form>
    </Dialog>
  );
}
