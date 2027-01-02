import { useQuery } from '@tanstack/react-query';
import { Link, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries, useSend } from '../api/queries';
import type { Alert, Incident } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { Missing, Status } from '../components/Status';
import { reveal } from '../components/text';
import ui from '../components/ui.module.css';
import { Untrusted, Words } from '../components/Untrusted';
import { Moment, plural } from '../components/values';
import { PageHeader } from '../shell/Page';
import { incidentTitle } from './Incidents';

export function IncidentPage() {
  const id = useParams().id ?? '';
  const incident = useQuery(queries.incident(id));
  if (incident.data !== undefined) {
    return <Details key={id} incident={incident.data} />;
  }
  const unknown = incident.error instanceof ApiProblem && [400, 404].includes(incident.error.status);
  return (
    <>
      <PageHeader title={unknown ? 'There is no such incident' : 'Incident'} />
      {unknown ? (
        <p>
          Go to the <Link to="/incidents">incidents</Link>.
        </p>
      ) : incident.error === null ? (
        <p role="status">Loading…</p>
      ) : (
        <Problem error={incident.error} />
      )}
    </>
  );
}

function Details({ incident }: { incident: Incident }) {
  const title = incidentTitle(incident);
  return (
    <>
      <PageHeader
        title={reveal(title)}
        name={<Untrusted text={title} />}
        above={
          <>
            <Link to="/incidents">Incidents</Link> / {incident.repository}
          </>
        }
        below={
          <div className={ui.chips}>
            <Status kind="incident" value={incident.state} />
            <span className={ui.muted}>
              opened <Moment at={incident.openedAt} />
              {incident.closedBy !== null && <> · closed by {incident.closedBy}</>}
            </span>
          </div>
        }
      >
        {incident.workItemId !== null && (
          <Link to={`/work-items/${incident.workItemId}`} className={ui.button}>
            Open the work item
          </Link>
        )}
      </PageHeader>
      <Analysis incident={incident} />
      <Action incident={incident} />
      <Acting incident={incident} />
      <Deployments incident={incident} />
      <Alerts incident={incident} />
    </>
  );
}

function Analysis({ incident }: { incident: Incident }) {
  const report = incident.report;
  return (
    <Card title="Analysis">
      {report === null ? (
        <Missing why={incident.withoutReport ?? 'There is no report yet.'} />
      ) : (
        <div className={ui.stack}>
          <p className={ui.notice}>
            {report.conclusive
              ? 'The agent says that the evidence points to one cause.'
              : 'The agent says that the evidence does not point to one cause.'}
          </p>
          <Words text={report.summary} agent="sre" />
          <h3>Possible causes</h3>
          <ol className={ui.list}>
            {report.candidates.map((candidate, index) => (
              <li key={index}>
                <Words text={`${candidate.cause}\n\n${candidate.evidence}`} agent="sre" />
              </li>
            ))}
          </ol>
          {report.affectedServices.length > 0 && (
            <p>
              Affected services: <Untrusted text={report.affectedServices.join(', ')} />
            </p>
          )}
          {report.suspectChanges.length > 0 && (
            <>
              <h3>Suspect changes</h3>
              <ul className={ui.list}>
                {report.suspectChanges.map((suspect, index) => (
                  <li key={index}>
                    <span className={ui.code}>
                      <Untrusted text={suspect.commit} />
                    </span>
                    : <Untrusted text={suspect.reason} />
                  </li>
                ))}
              </ul>
            </>
          )}
          {report.tried != null && report.tried !== '' && (
            <p className={ui.muted}>
              What was looked at: <Untrusted text={report.tried} />
            </p>
          )}
        </div>
      )}
    </Card>
  );
}

function Action({ incident }: { incident: Incident }) {
  const { proposal, execution } = incident;
  if (proposal === null) {
    return null;
  }
  const waiting = !proposal.requested && incident.state !== 'CLOSED';
  return (
    <Card title="Action on production" waiting={waiting}>
      <div className={ui.stack}>
        <p>
          <strong>
            <Untrusted text={proposal.title} />
          </strong>
        </p>
        <p className={ui.muted}>
          Runbook {proposal.runbook}@{proposal.version} starts the workflow <Untrusted text={proposal.workflow} /> at{' '}
          <Untrusted text={proposal.ref} />
          {Object.entries(proposal.inputs).map(([name, value]) => (
            <span key={name}>
              , with {name} <span className={ui.code}>{value}</span>
            </span>
          ))}
        </p>
        {waiting && (
          <p>
            <Link to={`/approvals/${proposal.gateId}`}>Open the approval</Link>. Nothing starts before it.
          </p>
        )}
        {execution !== null && (
          <>
            <div className={ui.chips}>
              <Status kind="execution" value={execution.state} />
              {execution.recovery !== null && <Status kind="recovery" value={execution.recovery} />}
              <span className={ui.muted}>
                <Moment at={execution.startedAt} />
              </span>
            </div>
            {execution.reason !== null && (
              <p>
                <Untrusted text={execution.reason} />
              </p>
            )}
            {execution.signals.length > 0 && (
              <ul className={ui.list}>
                {execution.signals.map((signal) => (
                  <li key={signal.name} className={ui.chips}>
                    <Status kind="signal" value={signal.state} />
                    <span>
                      <Untrusted text={signal.name} />: before {signal.before ?? 'not known'}, after{' '}
                      {signal.after ?? 'not known'}
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </>
        )}
      </div>
    </Card>
  );
}

/** What the person on call does with it. The factory says which of it this person may do. */
function Acting({ incident }: { incident: Incident }) {
  const hotfix = useSend<null, { workItemId: string }>(
    () => `/incidents/${incident.id}/hotfix`,
    () => undefined,
    { once: true },
  );
  const close = useSend<null, undefined>(
    () => `/incidents/${incident.id}/close`,
    () => undefined,
    { once: true },
  );
  if (incident.actions.length === 0 && incident.hotfixes.length === 0) {
    return null;
  }
  return (
    <Card title="What you can do">
      <div className={ui.stack}>
        {incident.hotfixes.length > 0 && (
          <ul className={ui.list}>
            {incident.hotfixes.map((workItem, index) => (
              <li key={workItem}>
                <Link to={`/work-items/${workItem}`}>Hotfix {index + 1}</Link>
              </li>
            ))}
          </ul>
        )}
        {incident.actions.includes('HOTFIX') && (
          <div className={ui.stack}>
            <p className={ui.muted}>
              A hotfix is new work in your name with the report as data. It passes every stage, check and approval.
            </p>
            <div className={ui.actions}>
              <button
                type="button"
                className={ui.button}
                disabled={hotfix.pending}
                onClick={() => {
                  hotfix.send(null);
                }}
              >
                Start a hotfix
              </button>
            </div>
            <Problem error={hotfix.problem} doing="No hotfix was started." />
          </div>
        )}
        {incident.actions.includes('CLOSE') && (
          <div className={ui.stack}>
            <p className={ui.muted}>
              Closing ends the analysis and withdraws a waiting approval. A new alert opens another incident.
            </p>
            <div className={ui.actions}>
              <button
                type="button"
                className={ui.button}
                disabled={close.pending}
                onClick={() => {
                  close.send(null);
                }}
              >
                Close the incident
              </button>
            </div>
            <Problem error={close.problem} doing="The incident was not closed." />
          </div>
        )}
      </div>
    </Card>
  );
}

function Deployments({ incident }: { incident: Incident }) {
  return (
    <Card title="Deployments before it">
      {incident.deployments.length === 0 ? (
        <Missing why="None is known in the 24 hours before." />
      ) : (
        <ul className={ui.list}>
          {incident.deployments.map((deployment) => (
            <li key={`${deployment.commit} ${deployment.deployedAt}`} className={ui.stack}>
              <p>
                <span className={ui.code}>{deployment.commit.slice(0, 12)}</span> on{' '}
                <Moment at={deployment.deployedAt} />
              </p>
              {deployment.commits.length > 0 && (
                <ul>
                  {deployment.commits.map((commit) => (
                    <li key={commit.sha}>
                      <span className={ui.code}>{commit.sha.slice(0, 12)}</span> <Untrusted text={commit.subject} />
                    </li>
                  ))}
                </ul>
              )}
              {deployment.workItems.length > 0 && (
                <p>
                  Work of the factory in it:{' '}
                  {deployment.workItems.map((workItem, index) => (
                    <span key={workItem}>
                      {index > 0 && ', '}
                      <Link to={`/work-items/${workItem}`}>{workItem.slice(0, 8)}</Link>
                    </span>
                  ))}
                </p>
              )}
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}

function Alerts({ incident }: { incident: Incident }) {
  return (
    <Card title={incident.alerts.length === 0 ? 'Signals that got worse' : 'Alerts'}>
      {incident.alerts.length === 0 ? (
        <ul className={ui.list}>
          {incident.signals.map((signal) => (
            <li key={signal}>
              <Untrusted text={signal} />
            </li>
          ))}
        </ul>
      ) : (
        <div className={ui.stack}>
          <p className={ui.muted}>
            {plural(incident.received, 'alert')} received. These are the words of their sender, not checked.
          </p>
          <ul className={ui.list}>
            {incident.alerts.map((alert, index) => (
              <li key={index}>
                <OneAlert alert={alert} />
              </li>
            ))}
          </ul>
        </div>
      )}
    </Card>
  );
}

function OneAlert({ alert }: { alert: Alert }) {
  const said = [...Object.entries(alert.labels), ...Object.entries(alert.annotations)];
  return (
    <div className={ui.stack}>
      <p className={ui.muted}>
        {alert.startsAt === null ? 'Start not known' : <Moment at={alert.startsAt} />}
        {alert.resolvedAt !== null && (
          <>
            {' '}
            · resolved <Moment at={alert.resolvedAt} />
          </>
        )}
      </p>
      <Words text={said.map(([name, value]) => `${name}: ${value}`).join('\n')} />
    </div>
  );
}
