import { useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router';
import { queries } from '../api/queries';
import type { RunSummary } from '../api/types';
import { Problem } from '../components/Problem';
import { describe, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { duration, Moment, Money } from '../components/values';
import { PageHeader } from '../shell/Page';
import styles from './Runs.module.css';
import list from './WorkItems.module.css';

/** The filters and the page are in the address, so that it can be shared and survives a reload. */
const PARAMETERS = ['role', 'status', 'repository', 'purpose', 'before'];
const STATUSES = ['QUEUED', 'RUNNING', 'SUCCEEDED', 'DEFECTS_FOUND', 'FAILED', 'CANCELLED'];
const PURPOSES = ['WORK', 'TRIAL', 'PROPOSAL', 'REPLAY'];

function apiSearch(address: URLSearchParams): string {
  const search = new URLSearchParams();
  for (const [name, value] of address) {
    if (PARAMETERS.includes(name) && value !== '') {
      search.append(name, value);
    }
  }
  return search.size === 0 ? '' : `?${search.toString()}`;
}

export function Runs() {
  const [address, setAddress] = useSearchParams();
  const page = useQuery(queries.runs(apiSearch(address)));

  function set(name: string, value: string) {
    const next = new URLSearchParams(address);
    // Another filter is another list, which starts at its newest.
    next.delete('before');
    if (value === '') {
      next.delete(name);
    } else {
      next.set(name, value);
    }
    setAddress(next, { replace: true });
  }

  function at(before: string | null): string {
    const next = new URLSearchParams(address);
    next.delete('before');
    if (before !== null) {
      next.set('before', before);
    }
    return `?${next.toString()}`;
  }

  const filtered = ['role', 'status', 'repository', 'purpose'].some((name) => address.has(name));
  return (
    <>
      <PageHeader title="Agent runs" />
      <Filters address={address} set={set} />
      <section className={ui.card} aria-label="Runs, newest first">
        <Problem error={page.data === undefined ? page.error : null} />
        {page.data === undefined && page.error === null && <p role="status">Loading…</p>}
        {page.data?.runs.length === 0 && <p>{filtered ? 'No run matches these filters.' : 'No agent has run yet.'}</p>}
        <ul className={ui.list}>
          {page.data?.runs.map((run) => (
            <li key={run.runId}>
              <RunRow run={run} />
            </li>
          ))}
        </ul>
      </section>
      {(address.has('before') || page.data?.next != null) && (
        <nav aria-label="Pages" className={ui.actions}>
          {address.has('before') && (
            <Link to={at(null)} className={ui.button}>
              Newest
            </Link>
          )}
          {page.data?.next != null && (
            <Link to={at(page.data.next)} className={ui.button}>
              Older
            </Link>
          )}
        </nav>
      )}
    </>
  );
}

function Filters({ address, set }: { address: URLSearchParams; set: (name: string, value: string) => void }) {
  const repositories = useQuery(queries.repositories);
  const role = address.get('role') ?? '';
  const repository = address.get('repository') ?? '';
  // One that is no longer configured still has runs.
  const names = new Set([...(repositories.data ?? []), ...(repository === '' ? [] : [repository])]);
  return (
    <div role="search" className={styles.filters} aria-label="Filter runs">
      {/* Roles differ by installation, so they are typed. Keyed, so that the field follows the address. */}
      <form
        key={role}
        onSubmit={(event) => {
          event.preventDefault();
          const value = new FormData(event.currentTarget).get('role');
          set('role', typeof value === 'string' ? value.trim() : '');
        }}
      >
        <label className={ui.field}>
          Role
          <input
            name="role"
            defaultValue={role}
            placeholder="All"
            autoComplete="off"
            onBlur={(event) => {
              if (event.target.value.trim() !== role) {
                set('role', event.target.value.trim());
              }
            }}
          />
        </label>
      </form>
      <Choice name="status" label="Status" value={address.get('status') ?? ''} set={set}>
        {STATUSES.map((status) => (
          <option key={status} value={status}>
            {describe('run', status).words}
          </option>
        ))}
      </Choice>
      <Choice name="repository" label="Repository" value={repository} set={set}>
        {[...names].map((name) => (
          <option key={name}>{name}</option>
        ))}
      </Choice>
      <Choice name="purpose" label="Purpose" value={address.get('purpose') ?? ''} set={set}>
        {PURPOSES.map((purpose) => (
          <option key={purpose} value={purpose}>
            {describe('purpose', purpose).words}
          </option>
        ))}
      </Choice>
    </div>
  );
}

function Choice({
  name,
  label,
  value,
  set,
  children,
}: {
  name: string;
  label: string;
  value: string;
  set: (name: string, value: string) => void;
  children: React.ReactNode;
}) {
  return (
    <label className={ui.field}>
      {label}
      <select
        value={value}
        onChange={(event) => {
          set(name, event.target.value);
        }}
      >
        <option value="">All</option>
        {children}
      </select>
    </label>
  );
}

function RunRow({ run }: { run: RunSummary }) {
  return (
    <div className={list.item}>
      <div className={list.what}>
        <Link to={`/runs/${run.runId}`} className={list.title}>
          {run.agentRole} {run.agentVersion} · {run.stage}
          {run.task !== null && `, task ${run.task}`}
        </Link>
        <div className={ui.muted}>
          {run.repository === '' ? 'No repository' : run.repository} ·{' '}
          {run.startedAt === null ? (
            <>
              requested <Moment at={run.requestedAt} />
            </>
          ) : (
            <>
              started <Moment at={run.startedAt} />
            </>
          )}
        </div>
        <div className={ui.code}>{run.runId}</div>
      </div>
      <div className={list.state}>
        <Status kind="run" value={run.status} />
        {run.purpose !== 'WORK' && <Status kind="purpose" value={run.purpose} />}
        <span className={ui.muted}>
          {run.durationMillis === null ? 'Duration not known' : duration(run.durationMillis / 1000)}
        </span>
        <span className={ui.muted}>
          <Money cost={{ usd: run.costUsd, complete: run.costComplete }} none="" />
        </span>
      </div>
    </div>
  );
}
