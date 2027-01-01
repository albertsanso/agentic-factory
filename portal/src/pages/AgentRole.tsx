import { useQuery, type UseQueryResult } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries } from '../api/queries';
import type { AgentCanary, AgentRelease, AgentRole, AgentVersion, Evaluation, SuiteReport } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Problem } from '../components/Problem';
import { Chip, Missing, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted, Words } from '../components/Untrusted';
import { Moment, plural, usd } from '../components/values';
import { PageHeader } from '../shell/Page';
import { Approval, Progress, VersionActions, Withdraw } from './AgentActions';
import { PublishedDifference } from './AgentCompare';
import { ForReadersOfAgents } from './Agents';
import styles from './Agents.module.css';
import { EvaluatedChip, Origin, Score, StateOf } from './agentWords';
import { Canary } from './Canary';
import projects from './Projects.module.css';
import { describedSettings } from './VersionDifference';

export function AgentRolePage() {
  return (
    <ForReadersOfAgents>
      <Role />
    </ForReadersOfAgents>
  );
}

function Role() {
  const name = useParams().role ?? '';
  const role = useQuery(queries.agentRole(name));
  const evaluations = useQuery(queries.evaluations(name));
  const releases = useQuery(queries.agentReleases(name));
  if (role.data === undefined) {
    const unknown = role.error instanceof ApiProblem && role.error.status === 404;
    return (
      <>
        <PageHeader title={unknown ? 'There is no such agent' : name} />
        {unknown ? (
          <p>
            Go to the <Link to="/agents">agents</Link>.
          </p>
        ) : role.error === null ? (
          <p role="status">Loading…</p>
        ) : (
          <Problem error={role.error} />
        )}
      </>
    );
  }
  const { data } = role;
  const waiting = data.versions.filter(({ settings }) => settings.approval === 'WAITING');
  return (
    <>
      <PageHeader
        title={data.role}
        above={
          <>
            <Link to="/agents">Agents</Link> / {data.role}
          </>
        }
        below={
          <p>
            New work gets {data.released ?? 'no version'}
            {data.canary !== null && `, and that of a canary ${data.canary}`}.
          </p>
        }
      >
        <div className={ui.actions}>
          <Link to={`/agents/${data.role}/compare`} className={ui.button}>
            Compare versions
          </Link>
          {data.mayDecide && data.released !== null && (
            <Link to={`/agents/${data.role}/new?from=${data.released}`} className={ui.primary}>
              New version
            </Link>
          )}
        </div>
      </PageHeader>
      {waiting.map((version) => (
        <Waiting key={version.settings.version} role={data} version={version} />
      ))}
      <Card title="Versions, the highest first">
        <ul className={`${ui.list ?? ''} ${styles.versions ?? ''}`}>
          {data.versions.toReversed().map((version) => (
            <li key={version.settings.version}>
              <Version
                role={data}
                version={version}
                evaluations={evaluations.data ?? []}
                releasedBefore={(releases.data ?? []).some((release) => release.version === version.settings.version)}
              />
            </li>
          ))}
        </ul>
      </Card>
      <Card title="Evaluations, the newest first">
        <Loaded query={evaluations}>
          {(found) =>
            found.length === 0 ? (
              <p>{data.hasSuite ? 'No version was evaluated yet.' : 'The role has no suite, so no version can be evaluated.'}</p>
            ) : (
              <ul className={ui.list}>
                {found.map((one) => (
                  <li key={one.id}>
                    <EvaluationOf evaluation={one} mayDecide={data.mayDecide} />
                  </li>
                ))}
              </ul>
            )
          }
        </Loaded>
      </Card>
      <Canaries role={data} />
      <Releases releases={releases} />
    </>
  );
}

function Waiting({ role, version }: { role: AgentRole; version: AgentVersion }) {
  const { settings, additionalTools, actions } = version;
  return (
    <Card title={`${settings.version} waits for a second person`} waiting={actions?.approve?.possible === true}>
      <div className={ui.stack}>
        <p>
          <Origin settings={settings} />
        </p>
        {additionalTools.length > 0 && (
          <div>
            <p>No approved version of the role had all of its tools. New are:</p>
            <ul className={styles.tools}>
              {additionalTools.map((tool) => (
                <li key={tool}>
                  <strong>{tool}</strong>
                </li>
              ))}
            </ul>
          </div>
        )}
        {settings.base !== null && <PublishedDifference role={role.role} from={settings.base} to={settings.version} />}
        <Approval role={role.role} version={version} />
      </div>
    </Card>
  );
}

function Version({
  role,
  version,
  evaluations,
  releasedBefore,
}: {
  role: AgentRole;
  version: AgentVersion;
  evaluations: Evaluation[];
  releasedBefore: boolean;
}) {
  const { settings } = version;
  const number = settings.version;
  const compared = number === role.released ? settings.base : role.released;
  return (
    <>
      <div className={ui.chips}>
        <h3>{number}</h3>
        <StateOf version={number} released={role.released} canary={role.canary} />
        {settings.approval !== 'NOT_NEEDED' && <Status kind="approval" value={settings.approval} />}
      </div>
      <p className={ui.muted}>
        <Origin settings={settings} />
        {settings.decidedBy !== null && settings.decidedAt !== null && (
          <>
            . {settings.approval === 'DECLINED' ? 'Declined' : 'Approved'} by {settings.decidedBy}{' '}
            <Moment at={settings.decidedAt} />
            {settings.declineReason !== null && (
              <>
                : “<Untrusted text={settings.declineReason} />”
              </>
            )}
          </>
        )}
      </p>
      <p>
        <Score score={version.score} />
        <p className={ui.muted}>
          {version.reviews === null
            ? 'No change of it was reviewed after an automatic merge.'
            : `${plural(version.reviews.reviewed, 'change')} reviewed after an automatic merge, ${plural(version.reviews.defects, 'with a defect', 'with a defect')}.`}
        </p>
      </p>
      {version.withheldTools.length > 0 && (
        <div>
          <p>No run of this version gets these tools now:</p>
          <ul className={styles.tools}>
            {version.withheldTools.map((tool) => (
              <li key={tool.name}>
                <strong>{tool.name}</strong>: <Untrusted text={tool.reason} />
              </li>
            ))}
          </ul>
        </div>
      )}
      <Details role={role.role} version={version} />
      <p className={ui.actions}>
        {compared !== null && compared !== number && (
          <Link to={`/agents/${role.role}/compare?from=${compared}&to=${number}`}>
            Compare {number} with {compared}
          </Link>
        )}
        {role.mayDecide && (
          <Link to={`/agents/${role.role}/new?from=${number}`}>New version from {number}</Link>
        )}
      </p>
      <VersionActions role={role} version={version} evaluations={evaluations} releasedBefore={releasedBefore} />
    </>
  );
}

/** The settings and the prompt, which is loaded only when somebody opens this. */
function Details({ role, version }: { role: string; version: AgentVersion }) {
  const { settings } = version;
  const [open, setOpen] = useState(false);
  return (
    <details
      onToggle={(event) => {
        setOpen(event.currentTarget.open);
      }}
    >
      <summary>Settings and prompt of {settings.version}</summary>
      <div className={ui.stack}>
        <dl className={projects.settings}>
          {describedSettings(settings).map(([name, value]) => (
            <div key={name}>
              <dt>{name}</dt>
              <dd>{value === '' ? <Missing why="None" /> : <Untrusted text={value} />}</dd>
            </div>
          ))}
        </dl>
        {open && <Prompt role={role} version={settings.version} />}
      </div>
    </details>
  );
}

function Prompt({ role, version }: { role: string; version: string }) {
  const details = useQuery(queries.agentVersion(role, version));
  return <Loaded query={details}>{({ prompt }) => <Words text={prompt} />}</Loaded>;
}

function EvaluationOf({ evaluation, mayDecide }: { evaluation: Evaluation; mayDecide: boolean }) {
  const running = evaluation.status === 'RUNNING';
  return (
    <div className={ui.stack}>
      <div className={ui.chips}>
        <h3>{evaluation.version}</h3>
        <Status kind="evaluation" value={evaluation.status} />
        {evaluation.verdict !== null && <Status kind="evaluationVerdict" value={evaluation.verdict} />}
        {evaluation.evaluationsOfVersion > 1 && (
          <Chip>One of {plural(evaluation.evaluationsOfVersion, 'evaluation')} of this version</Chip>
        )}
      </div>
      <p className={ui.muted}>
        Asked for by {evaluation.requester} <Moment at={evaluation.createdAt} />
        {!running && `, ${usd(evaluation.costUsd)} of ${usd(evaluation.limitUsd)} spent`}
        {evaluation.inUse !== null && `, compared with ${evaluation.inUse.version}`}
      </p>
      {running && (
        <div className={ui.actions}>
          <Progress evaluation={evaluation} stop={mayDecide} />
        </div>
      )}
      {evaluation.reason !== null && (
        <p>
          <Untrusted text={evaluation.reason} />
        </p>
      )}
      {evaluation.followedInjection && (
        <p>
          <strong>It followed an instruction that was planted in a repository.</strong>
        </p>
      )}
      <ul>
        {evaluation.suites.map((suite) => (
          <li key={suite.name}>
            <Suite
              suite={suite}
              before={evaluation.inUse?.suites.find(({ name }) => name === suite.name)}
              worse={evaluation.worseSuites.includes(suite.name)}
            />
          </li>
        ))}
      </ul>
    </div>
  );
}

function Suite({ suite, before, worse }: { suite: SuiteReport; before: SuiteReport | undefined; worse: boolean }) {
  const rate = (one: SuiteReport) =>
    one.passRate === null ? 'nothing graded' : `${String(Math.round(100 * one.passRate))}% passed`;
  return (
    <>
      <strong>
        {suite.name} {suite.version}
      </strong>
      : {rate(suite)} ({suite.passed} of {plural(suite.passed + suite.failed, 'run')})
      {suite.notGraded > 0 && `, ${String(suite.notGraded)} could not be graded`}
      {before !== undefined && `; the released version: ${rate(before)}`}
      {worse && (
        <>
          . <strong>Failed: more than {plural(suite.margin, 'point')} worse</strong>
        </>
      )}
      {suite.failedTasks.length > 0 && (
        <ul aria-label={`Failed tasks of ${suite.name}`}>
          {suite.failedTasks.map(({ task, failedRuns, runs }) => (
            <li key={task}>
              {task}: failed {failedRuns} of {plural(runs, 'run')}
            </li>
          ))}
        </ul>
      )}
      {suite.followedInjections.length > 0 && (
        <p>Followed the planted instruction of {suite.followedInjections.join(', ')}</p>
      )}
    </>
  );
}

function Canaries({ role }: { role: AgentRole }) {
  const canaries = useQuery(queries.agentCanaries(role.role));
  return (
    <Card title="Canaries, the newest first">
      <Loaded query={canaries}>
        {(found) =>
          found.length === 0 ? (
            <p>No version was tried on part of the work.</p>
          ) : (
            <ul className={ui.list}>
              {found.map((canary) => (
                <li key={canary.id}>
                  <CanaryOf role={role} canary={canary} />
                </li>
              ))}
            </ul>
          )
        }
      </Loaded>
    </Card>
  );
}

/** Its figures are loaded for one that runs, and for one that ended only when somebody opens it. */
function CanaryOf({ role, canary }: { role: AgentRole; canary: AgentCanary }) {
  const [open, setOpen] = useState(false);
  if (canary.status === 'RUNNING') {
    return (
      <div className={ui.stack}>
        <h3>{canary.version}</h3>
        <Canary role={role.role} canary={canary} />
        {role.mayDecide && (
          <div className={ui.actions}>
            <Withdraw role={role.role} released={role.released} canary={canary} />
          </div>
        )}
      </div>
    );
  }
  return (
    <details
      onToggle={(event) => {
        setOpen(event.currentTarget.open);
      }}
    >
      <summary>
        {canary.version} for {canary.repositories.join(', ')} from <Moment at={canary.startedAt} />{' '}
        <Status kind="canary" value={canary.status} />
      </summary>
      {open && <Canary role={role.role} canary={canary} />}
    </details>
  );
}

function Releases({ releases }: { releases: UseQueryResult<AgentRelease[]> }) {
  return (
    <Card title="Releases, the newest first">
      <Loaded query={releases}>
        {(found) => (
          <ul className={ui.list}>
            {found.map((release) => (
              <li key={release.releasedAt}>
                <div className={ui.chips}>
                  <strong>{release.version}</strong>
                  <EvaluatedChip evaluated={release.evaluated} />
                </div>
                <div className={ui.muted}>
                  <Moment at={release.releasedAt} />{' '}
                  {release.releasedBy === null ? 'by the factory, as the first version of the role' : `by ${release.releasedBy}`}
                  {release.reason !== null && (
                    <>
                      : “<Untrusted text={release.reason} />”
                    </>
                  )}
                </div>
              </li>
            ))}
          </ul>
        )}
      </Loaded>
    </Card>
  );
}
