import { useQuery } from '@tanstack/react-query';
import { useId } from 'react';
import { Link, useSearchParams } from 'react-router';
import { queries } from '../api/queries';
import type { WorkItemSummary } from '../api/types';
import { DEFAULT_PROJECT, projectName } from '../components/project';
import { Problem } from '../components/Problem';
import { describe, Status, Tier, WORK_ITEM_STATUSES } from '../components/Status';
import { Untrusted } from '../components/Untrusted';
import { Moment, Money } from '../components/values';
import ui from '../components/ui.module.css';
import { PageHeader } from '../shell/Page';
import styles from './WorkItems.module.css';

/** The filters and the page are in the address, so that it can be shared and survives a reload. */
const PARAMETERS = ['project', 'repository', 'stage', 'started', 'status', 'before'];

function apiSearch(address: URLSearchParams): string {
  const search = new URLSearchParams();
  for (const [name, value] of address) {
    if (PARAMETERS.includes(name) && value !== '') {
      search.append(name, value);
    }
  }
  return search.size === 0 ? '' : `?${search.toString()}`;
}

export function WorkItems() {
  const [address, setAddress] = useSearchParams();
  const page = useQuery(queries.workItems(apiSearch(address)));

  function filter(change: (parameters: URLSearchParams) => void) {
    const next = new URLSearchParams(address);
    // Another filter is another list, which starts at its newest.
    next.delete('before');
    change(next);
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

  const filtered = ['project', 'repository', 'stage', 'started', 'status'].some((name) => address.has(name));
  return (
    <>
      <PageHeader title="Work items">
        <Link to="/new" className={ui.primary}>
          New intent
        </Link>
      </PageHeader>
      <Filters address={address} filter={filter} />
      <section className={ui.card} aria-label="Work items, newest first">
        <Problem error={page.data === undefined ? page.error : null} />
        {page.data === undefined && page.error === null && <p role="status">Loading…</p>}
        {page.data?.items.length === 0 && (
          <p>{filtered ? 'No work item matches these filters.' : 'There is no work yet.'}</p>
        )}
        <ul className={ui.list}>
          {page.data?.items.map((workItem) => (
            <li key={workItem.id}>
              <WorkItemRow workItem={workItem} />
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

function Filters({
  address,
  filter,
}: {
  address: URLSearchParams;
  filter: (change: (parameters: URLSearchParams) => void) => void;
}) {
  const repositories = useQuery(queries.repositories);
  const projects = useQuery(queries.projects);
  const chosenProjects = address.getAll('project').filter((key) => key !== '');
  // Several come from the dashboard; choosing one here replaces them.
  const project = chosenProjects.join(' ');
  const repository = address.get('repository') ?? '';
  const chosen = address.getAll('status');
  const stage = address.get('stage') ?? '';
  // One that is no longer configured still has work.
  const names = new Set([...(repositories.data ?? []), ...(repository === '' ? [] : [repository])]);
  // One that nobody told this user about is shown by its key: the list for it is empty, and says no more.
  const keys = new Set([
    DEFAULT_PROJECT,
    ...(projects.data?.projects.map(({ key }) => key) ?? []),
    ...chosenProjects,
  ]);
  const statuses = useId();

  function set(name: string, value: string) {
    filter((parameters) => {
      if (value === '') {
        parameters.delete(name);
      } else {
        parameters.set(name, value);
      }
    });
  }

  return (
    <div role="search" className={styles.filters} aria-label="Filter work items">
      <label className={ui.field}>
        Project
        <select
          value={project}
          onChange={(event) => {
            set('project', event.target.value);
          }}
        >
          <option value="">All</option>
          {chosenProjects.length > 1 && <option value={project}>{chosenProjects.map(projectName).join(', ')}</option>}
          {[...keys].map((key) => (
            <option key={key} value={key}>
              {projectName(key)}
            </option>
          ))}
        </select>
      </label>
      <label className={ui.field}>
        Repository
        <select
          value={repository}
          onChange={(event) => {
            set('repository', event.target.value);
          }}
        >
          <option value="">All</option>
          {[...names].map((name) => (
            <option key={name}>{name}</option>
          ))}
        </select>
      </label>
      {/* Stages differ by workflow, so they are typed. Keyed, so that the field follows the address. */}
      <form
        key={stage}
        onSubmit={(event) => {
          event.preventDefault();
          const value = new FormData(event.currentTarget).get('stage');
          set('stage', typeof value === 'string' ? value.trim() : '');
        }}
      >
        <label className={ui.field}>
          Stage
          <input
            name="stage"
            defaultValue={stage}
            placeholder="All"
            autoComplete="off"
            onBlur={(event) => {
              if (event.target.value.trim() !== stage) {
                set('stage', event.target.value.trim());
              }
            }}
          />
        </label>
      </form>
      {address.has('started') && (
        <label className={styles.started}>
          <input
            type="checkbox"
            checked
            onChange={() => {
              set('started', '');
            }}
          />
          {address.get('started') === 'false' ? 'Only what has not started' : 'Only what has started'}
        </label>
      )}
      <fieldset className={styles.statuses} aria-labelledby={statuses}>
        <legend id={statuses}>Status</legend>
        {[...new Set([...WORK_ITEM_STATUSES, ...chosen])].map((status) => (
          <label key={status}>
            <input
              type="checkbox"
              checked={chosen.includes(status)}
              onChange={(event) => {
                filter((parameters) => {
                  const others = chosen.filter((other) => other !== status);
                  parameters.delete('status');
                  (event.target.checked ? [...others, status] : others).forEach((value) => {
                    parameters.append('status', value);
                  });
                });
              }}
            />
            {describe('workItem', status).words}
          </label>
        ))}
      </fieldset>
    </div>
  );
}

export function WorkItemRow({ workItem }: { workItem: WorkItemSummary }) {
  return (
    <div className={styles.item}>
      <div className={styles.what}>
        <Link to={`/work-items/${workItem.id}`} className={styles.title}>
          <Untrusted text={workItem.title} />
        </Link>
        <div className={ui.muted}>
          {workItem.repository} · {projectName(workItem.project)} · {workItem.requester} · <Moment at={workItem.receivedAt} />
        </div>
        {workItem.blockedReason !== null && (
          <p className={styles.reason}>
            <Untrusted text={workItem.blockedReason} />
          </p>
        )}
      </div>
      <div className={styles.state}>
        <Status kind="workItem" value={workItem.status} />
        <span className={ui.muted}>{workItem.stage ?? 'No stage yet'}</span>
        <Tier tier={workItem.tier} />
        <span className={ui.muted}>
          <Money cost={workItem.cost} none="No cost yet" />
        </span>
      </div>
    </div>
  );
}
