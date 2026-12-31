import { useQuery } from '@tanstack/react-query';
import { useId, useRef, useState } from 'react';
import { Link, useParams } from 'react-router';
import { ApiProblem, getFile } from '../api/client';
import { queries, releasesOf, useSend } from '../api/queries';
import type { OpenPoint, Release, ReleaseRepository, ReleaseSubmission } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { Missing, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { OutsideLink, Untrusted, Words } from '../components/Untrusted';
import { Moment } from '../components/values';
import { PageHeader } from '../shell/Page';
import { mayAct, setsUpProjects, useSession } from '../shell/session';
import { ProjectPath } from './Backlog';
import { DecideRelease } from './DecideRelease';

export function ReleasePage() {
  const { key = '', number = '' } = useParams();
  const release = useQuery(queries.release(key, number));
  if (release.data !== undefined) {
    // Keyed, so that nothing that was typed goes over to another release.
    return <Details key={`${key}/${number}`} project={key} release={release.data} />;
  }
  const unknown = release.error instanceof ApiProblem && [400, 404].includes(release.error.status);
  return (
    <>
      <PageHeader title={unknown ? 'There is no such release' : 'Release'} />
      {unknown ? (
        <p>
          Go to the <Link to="/projects">projects</Link>.
        </p>
      ) : release.error === null ? (
        <p role="status">Loading…</p>
      ) : (
        <Problem error={release.error} />
      )}
    </>
  );
}

const STATABLE = ['UNTESTED_CRITERION', 'OUTSIDE_CHANGE', 'NO_REASON'];

/** What can be done about a point that holds the sign-off. */
function remedy({ kind }: OpenPoint): string {
  if (STATABLE.includes(kind)) {
    return 'Make a statement about it.';
  }
  switch (kind) {
    case 'BUILD':
      return 'Wait for the build to pass, or read the release at another commit.';
    case 'READING':
      return 'Wait until the commits are read.';
    default:
      return 'Read the commits again.';
  }
}

function Details({ project, release }: { project: string; release: Release }) {
  const allowed = mayAct(useSession());
  const approvals = useQuery(queries.releaseApprovals);
  const path = `${releasesOf(project)}/${String(release.number)}`;
  const move = useSend<string, Release>(
    (action) => `${path}/${action}`,
    () => ({ revision: release.revision }),
  );
  const draft = release.status === 'DRAFT';
  const editable = draft && allowed;
  const decidable =
    approvals.data?.approvals.find((one) => one.project === project && one.number === release.number)?.roles ?? [];
  const signOff = release.signOff;

  return (
    <>
      <PageHeader
        title={`Release ${release.version}`}
        name={
          <>
            Release <Untrusted text={release.version} />
          </>
        }
        above={
          <ProjectPath project={project}>
            <Link to={`/projects/${project}/releases`}>Releases</Link>
          </ProjectPath>
        }
        below={
          <div className={ui.chips}>
            <Status kind="release" value={release.status} />
          </div>
        }
      >
        {allowed && (
          <div className={ui.actions}>
            {release.status === 'IN_SIGN_OFF' && (
              <button
                type="button"
                className={ui.button}
                disabled={move.pending}
                onClick={() => {
                  move.send('take-back');
                }}
              >
                Take back
              </button>
            )}
            {(draft ||
              release.status === 'IN_SIGN_OFF' ||
              (release.status === 'SIGNED' && release.repositories.every(({ tag }) => tag === null))) && (
              <button
                type="button"
                className={ui.button}
                disabled={move.pending}
                onClick={() => {
                  move.send('cancel');
                }}
              >
                Cancel the release
              </button>
            )}
          </div>
        )}
      </PageHeader>
      <Problem error={move.problem} doing="The release stays as it was." />
      <p className={ui.muted}>
        Prepared by {release.createdBy}, <Moment at={release.createdAt} />
      </p>
      {draft && (
        <Card title="What holds the sign-off" waiting={release.openPoints.length > 0}>
          <Holds release={release} path={path} editable={editable} />
          {editable && (
            <div className={ui.actions}>
              <button
                type="button"
                className={ui.primary}
                disabled={move.pending || release.reading || release.openPoints.length > 0}
                onClick={() => {
                  move.send('submit');
                }}
              >
                Submit for sign-off
              </button>
            </div>
          )}
        </Card>
      )}
      {release.status === 'SIGNED' && release.repositories.some(({ tagProblem }) => tagProblem !== null) && (
        <TagAgain path={path} />
      )}
      {(release.deployments.length > 0 || release.awaitingProduction.length > 0) && (
        <Card title="Deployments">
          <Deployments release={release} />
        </Card>
      )}
      <Card title="Commits">
        <Repositories release={release} path={path} editable={editable} />
      </Card>
      <Card title="Work items and criteria">
        <Matrix release={release} />
      </Card>
      <Card title="Changes from outside the factory">
        <Outside repositories={release.repositories} />
      </Card>
      <Card title="Statements of people">
        <Statements release={release} path={path} editable={editable} />
      </Card>
      <Card title="Notes">
        <Notes release={release} path={path} editable={editable} />
      </Card>
      <Card title="List of changes">
        {release.changesText === null || release.changesText === '' ? (
          <Missing why="Nothing was read yet." />
        ) : (
          <Words text={release.changesText} />
        )}
      </Card>
      {signOff !== null && (
        <Card title="Sign-off" waiting={decidable.length > 0}>
          <p>
            Submitted by {signOff.submittedBy}, <Moment at={signOff.submittedAt} />. It needs{' '}
            {signOff.requiredRoles.join(' and ')}.
          </p>
          <Decisions submission={signOff} />
          {release.status === 'IN_SIGN_OFF' && (
            <DecideRelease
              project={project}
              number={release.number}
              version={release.version}
              digest={signOff.digest}
              decidable={decidable}
              missing={release.missingRoles}
              needsSignature={signOff.needsSignature}
            />
          )}
        </Card>
      )}
      {signOff !== null && signOff.auditPackId !== null && (
        <Card title="Audit pack">
          <Pack path={path} name={`release-${project}-${String(release.number)}`} />
        </Card>
      )}
      <Earlier release={release} />
    </>
  );
}

function Deployments({ release }: { release: Release }) {
  return (
    <div className={ui.stack}>
      {release.awaitingProduction.length > 0 && release.deployments.some(({ production }) => production) && (
        <p>Not in production yet: {release.awaitingProduction.join(', ')}.</p>
      )}
      {release.deployments.length === 0 ? (
        <p>No deployment is known.</p>
      ) : (
        <ul className={ui.list}>
          {release.deployments.map((one) => (
            <li key={`${one.repository} ${one.environment} ${one.at}`}>
              {one.repository} to <Untrusted text={one.environment} />, <Moment at={one.at} />
              <div className={ui.muted}>
                {one.reportedBy === null ? 'Known from the platform' : `Reported by ${one.reportedBy}`}
                {one.url !== null && (
                  <>
                    {' · '}
                    <OutsideLink url={one.url}>Open</OutsideLink>
                  </>
                )}
              </div>
              {one.beforeSignOff && <p className={ui.wrong}>This came before the sign-off.</p>}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/** For operators, once what stood in the way of a tag is removed. */
function TagAgain({ path }: { path: string }) {
  const operator = setsUpProjects(useSession());
  const retry = useSend<null, Release>(
    () => `${path}/tags`,
    () => undefined,
  );
  if (!operator) {
    return null;
  }
  return (
    <div className={ui.stack}>
      <Problem error={retry.problem} doing="No tag was made." />
      <div className={ui.actions}>
        <button
          type="button"
          className={ui.button}
          disabled={retry.pending}
          onClick={() => {
            retry.send(null);
          }}
        >
          Try the tags again
        </button>
      </div>
    </div>
  );
}

/** The open points, and the statement that closes those that a person can speak for. */
function Holds({ release, path, editable }: { release: Release; path: string; editable: boolean }) {
  const id = useId();
  const [chosen, setChosen] = useState<string[]>([]);
  const [text, setText] = useState('');
  const state = useSend<{ revision: number; text: string; covers: string[] }, Release>(
    () => `${path}/statements`,
    (body) => body,
    {
      accepted: () => {
        setText('');
        setChosen([]);
      },
    },
  );
  if (release.reading) {
    return <p role="status">The commits are being read from the platform.</p>;
  }
  if (release.openPoints.length === 0) {
    return <p>Nothing holds it.</p>;
  }
  const statable = release.openPoints.filter((point) => STATABLE.includes(point.kind));
  // Points that were closed meanwhile are no longer chosen.
  const covers = chosen.filter((key) => statable.some((point) => point.key === key));
  return (
    <div className={ui.stack}>
      <ul className={ui.list}>
        {release.openPoints.map((point) => (
          <li key={point.key}>
            {editable && STATABLE.includes(point.kind) ? (
              <label>
                <input
                  type="checkbox"
                  checked={chosen.includes(point.key)}
                  onChange={(event) => {
                    setChosen(
                      event.target.checked ? [...chosen, point.key] : chosen.filter((key) => key !== point.key),
                    );
                  }}
                />{' '}
                <Untrusted text={point.description} />
              </label>
            ) : (
              <Untrusted text={point.description} />
            )}
            <div className={ui.muted}>{remedy(point)}</div>
          </li>
        ))}
      </ul>
      {editable && statable.length > 0 && (
        <form
          className={ui.form}
          noValidate
          onSubmit={(event) => {
            event.preventDefault();
            state.send({ revision: release.revision, text, covers });
          }}
        >
          <div className={ui.field}>
            <label htmlFor={`${id}-text`}>Statement</label>
            <textarea
              id={`${id}-text`}
              value={text}
              maxLength={4000}
              aria-describedby={`${id}-hint`}
              onChange={(event) => {
                setText(event.target.value);
              }}
            />
            <span id={`${id}-hint`} className={ui.hint}>
              Choose the points that it speaks for. Your name stands on it, and you cannot sign this release then.
            </span>
          </div>
          <Problem error={state.problem} doing="Your statement was not stored." />
          <div className={ui.actions}>
            <button
              type="submit"
              className={ui.button}
              disabled={state.pending || covers.length === 0 || text.trim() === ''}
            >
              State it
            </button>
          </div>
        </form>
      )}
    </div>
  );
}

function short(commit: string): string {
  return commit.slice(0, 12);
}

function Repositories({ release, path, editable }: { release: Release; path: string; editable: boolean }) {
  const id = useId();
  const [commits, setCommits] = useState<Record<string, string>>({});
  const read = useSend<{ revision: number; commits: Record<string, string> }, Release>(
    () => `${path}/read`,
    (body) => body,
    {
      accepted: () => {
        setCommits({});
      },
    },
  );
  return (
    <div className={ui.stack}>
      <ul className={ui.list}>
        {release.repositories.map((repository) => (
          <li key={repository.repository}>
            <strong>{repository.repository}</strong>:{' '}
            {repository.commit === null ? (
              <Missing why="Not read yet." />
            ) : (
              <span className={ui.code}>
                {short(repository.from)}…{short(repository.commit)}
              </span>
            )}
            {repository.build !== null && (
              <div className={ui.chips}>
                <Status kind="releaseBuild" value={repository.build.state} />
                {repository.build.failed.length > 0 && <Untrusted text={repository.build.failed.join(', ')} />}
              </div>
            )}
            {repository.tag !== null && (
              <p>
                Tagged <span className={ui.code}>{repository.tag}</span>
              </p>
            )}
            {repository.tagProblem !== null && (
              <p className={ui.wrong}>
                No tag yet: <Untrusted text={repository.tagProblem} />
              </p>
            )}
            {repository.problem !== null && (
              <p className={ui.wrong}>
                <Untrusted text={repository.problem} />
              </p>
            )}
            {editable && (
              <div className={ui.field}>
                <label htmlFor={`${id}-${repository.repository}`}>Commit of {repository.repository}</label>
                <input
                  id={`${id}-${repository.repository}`}
                  value={commits[repository.repository] ?? ''}
                  placeholder="The latest"
                  onChange={(event) => {
                    setCommits({ ...commits, [repository.repository]: event.target.value });
                  }}
                />
              </div>
            )}
          </li>
        ))}
      </ul>
      {release.leftOut.length > 0 && (
        <p className={ui.muted}>Not part of it, as they have nothing new: {release.leftOut.join(', ')}.</p>
      )}
      <Problem error={read.problem} doing="The commits are not read again." />
      {editable && (
        <div className={ui.actions}>
          <button
            type="button"
            className={ui.button}
            disabled={read.pending || release.reading}
            onClick={() => {
              read.send({
                revision: release.revision,
                commits: Object.fromEntries(Object.entries(commits).filter(([, commit]) => commit.trim() !== '')),
              });
            }}
          >
            Read the commits again
          </button>
        </div>
      )}
    </div>
  );
}

/** Why each work item was done, and which tests cover its criteria, as far as the Tester said so. */
function Matrix({ release }: { release: Release }) {
  if (release.workItems.length === 0) {
    return <p>No work item of the factory is in it.</p>;
  }
  return (
    <ul className={ui.list}>
      {release.workItems.map((item) => (
        <li key={item.workItemId}>
          <Link to={`/work-items/${item.workItemId}`}>
            <strong>
              <Untrusted text={item.title === '' ? item.workItemId : item.title} />
            </strong>
          </Link>
          <div className={ui.muted}>
            {item.requirement !== null ? (
              <>
                Requirement {item.requirement.number}, version {item.requirement.version}:{' '}
                <Untrusted text={item.requirement.title} />
              </>
            ) : item.urgentReason !== null ? (
              <>
                Urgent: <Untrusted text={item.urgentReason} />
              </>
            ) : (
              'No requirement'
            )}
          </div>
          {item.criteria.length > 0 && (
            <ul>
              {item.criteria.map((criterion) => (
                <li key={criterion.id}>
                  {criterion.id}: <Untrusted text={criterion.text} />
                  <div>
                    <Status kind="coverage" value={criterion.covered ? 'COVERED' : 'NOT_COVERED'} />{' '}
                    {criterion.tests.length > 0 && <Untrusted text={criterion.tests.join(', ')} />}
                  </div>
                </li>
              ))}
            </ul>
          )}
        </li>
      ))}
    </ul>
  );
}

function Outside({ repositories }: { repositories: ReleaseRepository[] }) {
  const all = repositories.flatMap(({ repository, outside }) => outside.map((one) => ({ repository, ...one })));
  if (all.length === 0) {
    return <p>None.</p>;
  }
  return (
    <ul className={ui.list}>
      {all.map((one) => (
        <li key={`${one.repository} ${one.commit}`}>
          <Untrusted text={one.title} />
          <div className={ui.muted}>
            {one.repository} ·{' '}
            {one.author !== null && (
              <>
                <Untrusted text={one.author} /> ·{' '}
              </>
            )}
            {one.pullRequest === null || one.url === null ? (
              <span className={ui.code}>{short(one.commit)}</span>
            ) : (
              <OutsideLink url={one.url}>pull request {one.pullRequest}</OutsideLink>
            )}
          </div>
        </li>
      ))}
    </ul>
  );
}

function Statements({ release, path, editable }: { release: Release; path: string; editable: boolean }) {
  const withdraw = useSend<string, Release>(
    (statement) => `${path}/statements/${encodeURIComponent(statement)}?revision=${String(release.revision)}`,
    () => undefined,
    { method: 'DELETE' },
  );
  if (release.statements.length === 0) {
    return <p>None.</p>;
  }
  return (
    <>
      <ul className={ui.list}>
        {release.statements.map((statement) => (
          <li key={statement.id}>
            <Words text={statement.text} />
            <div className={ui.muted}>
              By {statement.author}, <Moment at={statement.at} />, about <Untrusted text={statement.covers.join(', ')} />
            </div>
            {editable && (
              <button
                type="button"
                className={ui.button}
                disabled={withdraw.pending}
                onClick={() => {
                  withdraw.send(statement.id);
                }}
              >
                Withdraw the statement of {statement.author}
              </button>
            )}
          </li>
        ))}
      </ul>
      <Problem error={withdraw.problem} doing="The statement stays." />
    </>
  );
}

/** The notes that people write, with what an agent wrote beside them until somebody takes it. */
function Notes({ release, path, editable }: { release: Release; path: string; editable: boolean }) {
  const id = useId();
  // Null while nothing was typed: then the field follows what is stored.
  const [written, setWritten] = useState<{ text: string; revision: number } | null>(null);
  const save = useSend<{ revision: number; notes: string }, Release>(
    () => path,
    (body) => body,
    {
      method: 'PATCH',
      accepted: () => {
        setWritten(null);
      },
    },
  );
  const ask = useSend<null, Release>(
    () => `${path}/drafts`,
    () => undefined,
  );
  const take = useSend<string, Release>(
    (draft) => `${path}/drafts/${encodeURIComponent(draft)}/take`,
    () => ({ revision: release.revision }),
    {
      accepted: () => {
        setWritten(null);
      },
    },
  );
  const { draft } = release;
  // Until somebody writes them, the notes are the list of changes.
  const notes = release.notes ?? release.changesText ?? '';
  if (!editable) {
    return notes === '' ? <Missing why="No notes." /> : <Words text={notes} />;
  }
  return (
    <div className={ui.stack}>
      <div className={ui.field}>
        <label htmlFor={`${id}-notes`}>Notes of the release</label>
        <textarea
          id={`${id}-notes`}
          rows={10}
          value={written?.text ?? notes}
          onChange={(event) => {
            setWritten({ text: event.target.value, revision: written?.revision ?? release.revision });
          }}
        />
      </div>
      <Problem error={save.problem} doing="The notes are not saved. What you wrote is still there." />
      <Problem error={ask.problem} doing="No draft was asked for." />
      <Problem error={take.problem} doing="The draft was not taken." />
      <div className={ui.actions}>
        <button
          type="button"
          className={ui.button}
          disabled={save.pending || written === null}
          onClick={() => {
            if (written !== null) {
              save.send({ revision: written.revision, notes: written.text });
            }
          }}
        >
          Save the notes
        </button>
        <button
          type="button"
          className={ui.button}
          disabled={ask.pending || draft?.status === 'RUNNING' || release.reading}
          onClick={() => {
            ask.send(null);
          }}
        >
          Ask an agent for a draft
        </button>
      </div>
      {draft !== null && (
        <section aria-label="Draft of an agent" className={ui.stack}>
          <div className={ui.chips}>
            <Status kind="releaseDraft" value={draft.status} />
            <span className={ui.muted}>asked for by {draft.requestedBy}</span>
          </div>
          {draft.failure !== null && (
            <p>
              <Untrusted text={draft.failure} />
            </p>
          )}
          {draft.text !== null && (
            <>
              <Words text={draft.text} />
              {draft.notMentioned.length > 0 && (
                <p className={ui.notice}>
                  It does not mention:{' '}
                  {draft.notMentioned
                    .map((missing) => release.workItems.find((item) => item.workItemId === missing)?.title ?? missing)
                    .join(', ')}
                </p>
              )}
              <div className={ui.actions}>
                <button
                  type="button"
                  className={ui.button}
                  disabled={take.pending}
                  onClick={() => {
                    take.send(draft.id);
                  }}
                >
                  Replace the notes with this draft
                </button>
              </div>
            </>
          )}
        </section>
      )}
    </div>
  );
}

function Decisions({ submission }: { submission: ReleaseSubmission }) {
  if (submission.decisions.length === 0) {
    return <p>Nobody has decided yet.</p>;
  }
  return (
    <ul className={ui.list}>
      {submission.decisions.map((decision) => (
        <li key={`${decision.role} ${decision.decidedAt}`}>
          {decision.approved ? 'Approved' : 'Refused'} by {decision.person} as {decision.role},{' '}
          <Moment at={decision.decidedAt} />
          {decision.meaning !== null && `, signed: “${decision.meaning}”`}
          {decision.comment !== null && (
            <>
              : <Untrusted text={decision.comment} />
            </>
          )}
        </li>
      ))}
    </ul>
  );
}

/** Submissions that were refused or taken back stay on record. */
function Earlier({ release }: { release: Release }) {
  const earlier = release.submissions.filter(
    (submission) => release.signOff === null || submission.submittedAt !== release.signOff.submittedAt,
  );
  if (earlier.length === 0) {
    return null;
  }
  return (
    <Card title="Earlier submissions">
      <ul className={ui.list}>
        {earlier.map((submission) => (
          <li key={submission.submittedAt}>
            Submitted by {submission.submittedBy}, <Moment at={submission.submittedAt} />
            <Decisions submission={submission} />
          </li>
        ))}
      </ul>
    </Card>
  );
}

/** The factory decides who gets the whole pack; the matrix is for everybody who sees the release. */
function Pack({ path, name }: { path: string; name: string }) {
  const [problem, setProblem] = useState<Error | null>(null);
  const sending = useRef(false);
  async function save(part: string, file: string) {
    if (sending.current) {
      return;
    }
    sending.current = true;
    setProblem(null);
    try {
      const blob = await getFile(`${path}/${part}`);
      const link = document.createElement('a');
      link.href = URL.createObjectURL(blob);
      link.download = file;
      link.click();
      URL.revokeObjectURL(link.href);
    } catch (e) {
      setProblem(e as Error);
    } finally {
      sending.current = false;
    }
  }
  return (
    <div className={ui.stack}>
      <p className={ui.muted}>
        The whole pack is for operators, auditors and approvers of the release. It holds what was submitted.
      </p>
      <Problem error={problem} doing="Nothing was downloaded." />
      <div className={ui.actions}>
        <button type="button" className={ui.button} onClick={() => void save('audit-pack', `audit-pack-${name}.zip`)}>
          Download the audit pack
        </button>
        <button
          type="button"
          className={ui.button}
          onClick={() => void save('traceability', `traceability-${name}.csv`)}
        >
          Download the traceability matrix
        </button>
      </div>
    </div>
  );
}
