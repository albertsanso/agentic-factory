import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { queries } from '../api/queries';
import type { AgentInUse } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { PageHeader } from '../shell/Page';
import { readsAgents, useSession } from '../shell/session';
import styles from './Agents.module.css';
import { AverageCost, KeepsChanges, Score, Tools } from './agentWords';
import { Canary } from './Canary';

/** For everybody who opens an address below /agents: requesters are told why they see nothing. */
export function ForReadersOfAgents({ children }: { children: React.ReactNode }) {
  const session = useSession();
  return readsAgents(session) ? (
    children
  ) : (
    <>
      <PageHeader title="Agents" />
      <p className={ui.notice}>
        Operators and auditors see the agents and their prompts, and you are signed in as {session.role}.
      </p>
    </>
  );
}

export function Agents() {
  return (
    <ForReadersOfAgents>
      <InUse />
    </ForReadersOfAgents>
  );
}

function InUse() {
  const versions = useQuery(queries.agentVersions);
  const canaries = (versions.data ?? []).filter(({ state }) => state === 'CANARY');
  return (
    <>
      <PageHeader title="Agents" above="The versions that new work gets, how well they do and what they cost" />
      <Card title="Versions in use">
        <Loaded query={versions}>{(data) => <Table versions={data} />}</Loaded>
        <p className={ui.muted}>
          The score is the share of runs that passed in the latest complete evaluation. The cost is that of the runs of
          the role per work item, for runs of the last 30 days.
        </p>
      </Card>
      {canaries.map(({ role, version }) => (
        <RunningCanary key={role} role={role} version={version} />
      ))}
    </>
  );
}

function RunningCanary({ role, version }: { role: string; version: string }) {
  const canaries = useQuery(queries.agentCanaries(role));
  return (
    <Card title={`Canary of ${role} ${version}`}>
      <Loaded query={canaries}>
        {(data) => {
          const running = data.find(({ status }) => status === 'RUNNING');
          return running === undefined ? (
            <p>It has ended.</p>
          ) : (
            <div className={ui.stack}>
              <Canary role={role} canary={running} />
              <p>
                <Link to={`/agents/${role}`}>Decide about it at the versions of {role}</Link>
              </p>
            </div>
          );
        }}
      </Loaded>
    </Card>
  );
}

function Table({ versions }: { versions: AgentInUse[] }) {
  if (versions.length === 0) {
    return <p>No role has a released version.</p>;
  }
  return (
    <table className={styles.table}>
      <thead>
        <tr>
          <th scope="col">Role and version</th>
          <th scope="col">State</th>
          <th scope="col">Model</th>
          <th scope="col">Tools</th>
          <th scope="col">Changes</th>
          <th scope="col">Score</th>
          <th scope="col">Cost per work item</th>
        </tr>
      </thead>
      <tbody>
        {versions.map((one) => (
          <tr key={`${one.role} ${one.state}`}>
            <th scope="row">
              <Link to={`/agents/${one.role}`}>
                {one.role} {one.version}
              </Link>
              {one.base !== null && <div className={ui.muted}>from the portal, based on {one.base}</div>}
            </th>
            <td data-label="State">
              <Status kind="agentState" value={one.state} />
              {one.repositories.length > 0 && <div className={ui.muted}>for {one.repositories.join(', ')}</div>}
            </td>
            <td data-label="Model">
              {one.model}, effort {one.effort}
            </td>
            <td data-label="Tools">
              <Tools tools={one.tools} />
            </td>
            <td data-label="Changes">
              <KeepsChanges keeps={one.keepsChanges} />
            </td>
            <td data-label="Score">
              <Score score={one.score} />
            </td>
            <td data-label="Cost per work item">
              <AverageCost cost={one.cost} />
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
