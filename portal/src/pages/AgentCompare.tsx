import { useQuery } from '@tanstack/react-query';
import { useId } from 'react';
import { Link, useParams, useSearchParams } from 'react-router';
import { queries } from '../api/queries';
import { Card, Loaded } from '../components/Card';
import ui from '../components/ui.module.css';
import { PageHeader } from '../shell/Page';
import { ForReadersOfAgents } from './Agents';
import { VersionDifference } from './VersionDifference';

/** Any two versions of a role. Which two is in the address, so that it can be shared. */
export function AgentCompare() {
  return (
    <ForReadersOfAgents>
      <Compare />
    </ForReadersOfAgents>
  );
}

function Compare() {
  const role = useParams().role ?? '';
  const [address, setAddress] = useSearchParams();
  const found = useQuery(queries.agentRole(role));
  const from = address.get('from') ?? found.data?.released ?? '';
  const to = address.get('to') ?? found.data?.versions.at(-1)?.settings.version ?? '';
  const numbers = found.data?.versions.map(({ settings }) => settings.version) ?? [];
  function choose(changed: { from?: string; to?: string }) {
    setAddress({ from, to, ...changed }, { replace: true });
  }
  return (
    <>
      <PageHeader
        title={`Compare versions of ${role}`}
        above={
          <>
            <Link to="/agents">Agents</Link> / <Link to={`/agents/${role}`}>{role}</Link>
          </>
        }
      />
      <Card title="Versions">
        <Loaded query={found}>
          {() => (
            <div className={ui.actions}>
              <Choice label="From" value={from} numbers={numbers} choose={(version) => { choose({ from: version }); }} />
              <Choice label="To" value={to} numbers={numbers} choose={(version) => { choose({ to: version }); }} />
            </div>
          )}
        </Loaded>
      </Card>
      {from !== '' && to !== '' && (
        <Card title={`What ${to} changes in ${from}`}>
          <PublishedDifference role={role} from={from} to={to} />
        </Card>
      )}
    </>
  );
}

function Choice({
  label,
  value,
  numbers,
  choose,
}: {
  label: string;
  value: string;
  numbers: string[];
  choose: (version: string) => void;
}) {
  const id = useId();
  return (
    <div className={ui.field}>
      <label htmlFor={id}>{label}</label>
      <select
        id={id}
        value={value}
        onChange={(event) => {
          choose(event.target.value);
        }}
      >
        {!numbers.includes(value) && <option value={value}>{value}</option>}
        {numbers.map((number) => (
          <option key={number} value={number}>
            {number}
          </option>
        ))}
      </select>
    </div>
  );
}

/** Of two published versions, loaded with their prompts. */
export function PublishedDifference({ role, from, to }: { role: string; from: string; to: string }) {
  const before = useQuery(queries.agentVersion(role, from));
  const after = useQuery(queries.agentVersion(role, to));
  return (
    <Loaded query={before}>
      {(old) => (
        <Loaded query={after}>
          {(now) => (
            <VersionDifference
              from={{ ...old.settings, prompt: old.prompt }}
              to={{ ...now.settings, prompt: now.prompt }}
              fromName={from}
              toName={to}
            />
          )}
        </Loaded>
      )}
    </Loaded>
  );
}
