import { useQuery } from '@tanstack/react-query';
import { useMemo, useRef, useState } from 'react';
import { Link, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries, useSend } from '../api/queries';
import type { Evidence, Gate } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Findings } from '../components/findings';
import { Problem } from '../components/Problem';
import { Missing, Status, Tier } from '../components/Status';
import { firstLine, reveal } from '../components/text';
import ui from '../components/ui.module.css';
import { Untrusted, Words } from '../components/Untrusted';
import { Elapsed, Moment } from '../components/values';
import { Changes, DownloadChange, readChange } from '../diff/Changes';
import { PageHeader } from '../shell/Page';
import { Decisions, RiskReasons } from './Gates';
import { latestOfEachStage } from './Results';

export function Approval() {
  const id = useParams().id ?? '';
  const gate = useQuery(queries.gate(id));
  if (gate.data !== undefined) {
    return <Details key={id} gate={gate.data} />;
  }
  const unknown = gate.error instanceof ApiProblem && [400, 404].includes(gate.error.status);
  return (
    <>
      <PageHeader title={unknown ? 'There is no such approval' : 'Approval'} />
      {unknown ? (
        <p>
          Go to the <Link to="/approvals">approvals</Link>.
        </p>
      ) : gate.error === null ? (
        <p role="status">Loading…</p>
      ) : (
        <Problem error={gate.error} />
      )}
    </>
  );
}

function Details({ gate }: { gate: Gate }) {
  const workItem = useQuery(queries.workItem(gate.workItemId));
  const reports = useQuery(queries.reports(gate.workItemId));
  const verifications = useQuery(queries.verifications(gate.workItemId));
  // Only of this gate and of the digest it names, so polling does not load it again.
  const change = useQuery(queries.change(gate.workItemId, `${gate.id} ${gate.change}`));
  const read = useMemo(() => (change.data === undefined ? null : readChange(change.data)), [change.data]);
  const isOther = change.data !== undefined && change.data.digest !== gate.change;
  const files = isOther ? null : (read?.files ?? null);
  const title = workItem.data === undefined ? 'Approval' : firstLine(workItem.data.description);
  const open = gate.status === 'OPEN';

  return (
    <>
      <PageHeader
        title={reveal(title)}
        name={<Untrusted text={title} />}
        above={
          <>
            <Link to="/approvals">Approvals</Link> / {workItem.data?.repository} / after the stage {gate.stage}
          </>
        }
        below={
          <div className={ui.chips}>
            <Status kind="gate" value={gate.status} />
            <Tier tier={gate.tier} />
            <span className={ui.muted}>
              {open ? (
                <>
                  waiting for <Elapsed since={gate.openedAt} />
                </>
              ) : (
                <>
                  opened <Moment at={gate.openedAt} />
                </>
              )}
            </span>
          </div>
        }
      >
        <Link to={`/work-items/${gate.workItemId}`} className={ui.button}>
          Open the work item
        </Link>
      </PageHeader>
      {workItem.data !== undefined && (
        <Card title="What was asked for">
          <Words text={workItem.data.description} />
          <p className={ui.muted}>By {workItem.data.requester}</p>
        </Card>
      )}
      <Card title="Change">
        <div className={ui.stack}>
          {isOther && (
            <p role="alert" className={ui.problem}>
              The change that was loaded is not the one that this approval is about, so it is not shown and there is
              nothing to decide here.
            </p>
          )}
          {!isOther && read?.problem != null && (
            <p role="alert" className={ui.problem}>
              The change cannot be shown, so it cannot be decided here. {read.problem} Download it to read it.
            </p>
          )}
          {change.data === undefined && change.error !== null && (
            <Problem error={change.error} doing="The change cannot be loaded, so there is nothing to decide yet." />
          )}
          {change.data === undefined && change.error === null && <p role="status">Loading the change…</p>}
          <div className={ui.actions}>
            {(isOther || (change.data === undefined && change.error !== null)) && (
              <button type="button" className={ui.button} onClick={() => void change.refetch()}>
                Load it again
              </button>
            )}
            <DownloadChange workItemId={gate.workItemId} />
            {files !== null && change.data?.baseCommit != null && (
              <span className={ui.muted}>
                compared with the commit <span className={ui.code}>{change.data.baseCommit}</span>
              </span>
            )}
          </div>
          {files !== null && <Changes files={files} />}
        </div>
      </Card>
      <Card title="Open findings">
        <Loaded query={verifications}>
          {(checked) => (
            <Loaded query={reports}>
              {(reported) => {
                const findings = [
                  ...latestOfEachStage(checked).flatMap((verification) =>
                    verification.findings
                      .filter((finding) => finding.acceptedBy === null)
                      .map((finding) => ({ ...finding, about: `${finding.check}, found by the checks of the factory` })),
                  ),
                  ...reported.flatMap((report) =>
                    report.findings.map((finding) => ({
                      ...finding,
                      about: `${finding.category}, found by the agent “${report.role}”`,
                    })),
                  ),
                ];
                return findings.length === 0 ? (
                  <Missing why={checked.length === 0 ? 'None. The factory checked nothing itself.' : 'None.'} />
                ) : (
                  <Findings findings={findings} />
                );
              }}
            </Loaded>
          )}
        </Loaded>
      </Card>
      <Card title="Evidence when the approval was asked for">
        <EvidenceList evidence={gate.evidence} />
      </Card>
      <Card title={`Why tier ${String(gate.tier)}`}>
        <RiskReasons reasons={gate.reasons} />
      </Card>
      <Card title="Who wrote the change">
        {gate.authors.length === 0 ? (
          <p>Only agents.</p>
        ) : (
          <p>
            Agents, and people who pushed commits: <Untrusted text={gate.authors.join(', ')} />. They cannot decide about
            it.
          </p>
        )}
      </Card>
      <Card title="Decisions">
        <Decisions gate={gate} />
      </Card>
      <Decide gate={gate} shown={files === null ? null : (change.data?.digest ?? null)} />
    </>
  );
}

const CHECKS: Record<string, string> = {
  TIER: 'Risk tier',
  AGENT_RAISED_TIER: 'An agent raised the tier',
  DELETED_FILE: 'Deleted file',
  BINARY_FILE: 'Binary file, which cannot be read here',
  REPORT: 'Report',
  FINDING: 'Finding',
};

function EvidenceList({ evidence }: { evidence: Evidence[] }) {
  return evidence.length === 0 ? (
    <Missing why="Nothing was recorded." />
  ) : (
    <ul className={ui.list}>
      {evidence.map((item, index) => (
        <li key={index} className={ui.stack}>
          <div className={ui.chips}>
            <Status kind="evidence" value={item.mark} />
            <span>{CHECKS[item.check] ?? item.check}</span>
            {item.subject !== null && (
              <span className={ui.code}>
                <Untrusted text={item.subject} />
              </span>
            )}
          </div>
          {item.detail !== null && <Words text={item.detail} agent={item.agentRole} />}
        </li>
      ))}
    </ul>
  );
}

/** {@code shown} is the digest that came with the change on this page, or null while none is shown. */
function Decide({ gate, shown }: { gate: Gate; shown: string | null }) {
  const [role, setRole] = useState<string | null>(null);
  const [comment, setComment] = useState('');
  const [missing, setMissing] = useState(false);
  const field = useRef<HTMLTextAreaElement>(null);
  const decision = useSend<{ decision: string; role: string; change: string; comment?: string }, Gate>(
    (input) => `/gates/${gate.id}/${input.decision}`,
    ({ role: as, change, comment: said }) => ({ role: as, change, comment: said }),
  );
  const roles = gate.decidable.roles;
  const chosen = role !== null && roles.includes(role) ? role : roles[0];

  if (chosen === undefined) {
    return (
      <Card title="Your decision">
        <p className={ui.notice}>{gate.decidable.reason ?? 'You cannot decide this'}.</p>
        <Problem error={decision.problem} doing="Your decision was not accepted." />
      </Card>
    );
  }
  if (shown === null) {
    return (
      <Card title="Your decision">
        <p className={ui.notice}>You can decide once the change is shown on this page.</p>
        <Problem error={decision.problem} />
      </Card>
    );
  }
  const others = gate.missingRoles.filter((missingRole) => missingRole !== chosen);
  return (
    <Card title="Your decision" waiting>
      <form
        className={ui.form}
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
        }}
      >
        {roles.length > 1 && (
          <div className={ui.field}>
            <label htmlFor="decide-as">Decide as</label>
            <select
              id="decide-as"
              aria-describedby="decide-as-hint"
              value={chosen}
              onChange={(event) => {
                setRole(event.target.value);
              }}
            >
              {roles.map((name) => (
                <option key={name}>{name}</option>
              ))}
            </select>
            <span id="decide-as-hint" className={ui.hint}>
              Each role needs another person, so you decide for one of them.
            </span>
          </div>
        )}
        <div className={ui.field}>
          <label htmlFor="comment">Comment</label>
          <textarea
            id="comment"
            ref={field}
            value={comment}
            aria-invalid={missing}
            aria-describedby="comment-missing comment-hint"
            onChange={(event) => {
              setComment(event.target.value);
            }}
          />
          <span id="comment-missing" className={ui.wrong} aria-live="polite">
            {missing && 'Say what should change: the agents work from your comment.'}
          </span>
          <span id="comment-hint" className={ui.hint}>
            Needed to request changes. An approval is sent without it.
          </span>
        </div>
        <p id="effect" className={ui.muted}>
          {others.length === 0
            ? 'This is the last approval that is missing: after it the work goes on.'
            : `${others.join(' and ')} must approve too: the work goes on only after that.`}{' '}
          Requested changes send the work back to the agents, and all approvals are needed again.
        </p>
        <div className={ui.actions}>
          <button
            type="button"
            className={ui.primary}
            aria-describedby="effect"
            disabled={decision.pending}
            onClick={() => {
              setMissing(false);
              decision.send({ decision: 'approve', role: chosen, change: shown });
            }}
          >
            Approve as {chosen}
          </button>
          <button
            type="button"
            className={ui.button}
            aria-describedby="effect"
            disabled={decision.pending}
            onClick={() => {
              if (comment.trim() === '') {
                setMissing(true);
                field.current?.focus();
                return;
              }
              setMissing(false);
              decision.send({ decision: 'request-changes', role: chosen, change: shown, comment }, () => {
                setComment('');
              });
            }}
          >
            Request changes as {chosen}
          </button>
        </div>
        <Problem error={decision.problem} doing="Your decision was not accepted." />
      </form>
    </Card>
  );
}
