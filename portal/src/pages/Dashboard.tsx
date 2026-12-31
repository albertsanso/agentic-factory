import { useQuery } from '@tanstack/react-query';
import { useId } from 'react';
import { Link, useSearchParams } from 'react-router';
import { queries } from '../api/queries';
import type { ActiveIteration, CampaignSummary, Overview, StageCount } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { DEFAULT_PROJECT, projectName } from '../components/project';
import { Missing, describe, OPEN_STATUSES } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { Moment, plural } from '../components/values';
import { PageHeader } from '../shell/Page';
import { decidesAgents, readsCampaigns, useSession } from '../shell/session';
import styles from './Dashboard.module.css';
import { CampaignRow } from './Campaigns';
import { FigureTiles } from './FigureTiles';
import { NeedsYou } from './NeedsYou';
import { type Scope, PERIODS, scopeOf, search } from './reporting';
import { WorkItemRow } from './WorkItems';

/** How many of the newest open work items are shown; the list has the others. */
const NEWEST = '5';

/** The first page. Each part asks by itself, so that one that fails leaves the others. */
export function Dashboard() {
  const [address, setAddress] = useSearchParams();
  const scope = scopeOf(address);
  const everything = useQuery(queries.overview(''));
  const overview = useQuery(queries.overview(search([], scope.projects)));
  const campaigns = readsCampaigns(useSession());
  // Only a factory without open work can be a new one.
  const any = useQuery({ ...queries.workItems('?limit=1'), enabled: everything.data?.open === 0 });
  // Agents can wait for a decision before there is any work.
  const agents = useQuery({ ...queries.agentDecisions, enabled: decidesAgents(useSession()) });

  if (everything.data?.open === 0 && any.data?.items.length === 0) {
    return (
      <>
        <PageHeader title="Dashboard" />
        <Card title="There is no work yet">
          <p>Write an intent: what should change, and in which repository. The factory does the rest and asks you when it needs you.</p>
          <p>
            <Link to="/new" className={ui.primary}>
              New intent
            </Link>
          </p>
        </Card>
        {agents.data !== undefined && agents.data.length > 0 && <NeedsYou overview={everything} />}
      </>
    );
  }

  function choose(change: (parameters: URLSearchParams) => void) {
    const next = new URLSearchParams(address);
    change(next);
    setAddress(next, { replace: true });
  }

  return (
    <>
      <PageHeader title="Dashboard">
        <Link to="/new" className={ui.primary}>
          New intent
        </Link>
      </PageHeader>
      <div className={styles.page}>
        <div className={styles.side}>
          <NeedsYou overview={everything} />
          <Card title="Active iterations">
            <Loaded query={overview}>{(found) => <ActiveIterations iterations={found.iterations} />}</Loaded>
          </Card>
          {campaigns && (
            <Card title="Campaigns">
              <Loaded query={everything}>{(found) => <Campaigns campaigns={found.campaigns} />}</Loaded>
            </Card>
          )}
        </div>
        <div className={styles.figures}>
          <Card title="Delivery">
            <Choice scope={scope} choose={choose} />
            <FigureTiles scope={scope} />
          </Card>
        </div>
        <div className={styles.stages}>
          <Card title="Open work by stage">
            <Loaded query={overview}>{(found) => <Stages overview={found} projects={scope.projects} />}</Loaded>
          </Card>
        </div>
        <div className={styles.work}>
          <NewestWork projects={scope.projects} />
        </div>
      </div>
    </>
  );
}

function Choice({ scope, choose }: { scope: Scope; choose: (change: (parameters: URLSearchParams) => void) => void }) {
  const projects = useQuery(queries.projects);
  const legend = useId();
  const hint = useId();
  // One that nobody told this user about is shown by its key, and adds nothing.
  const keys = new Set([DEFAULT_PROJECT, ...(projects.data?.projects.map(({ key }) => key) ?? []), ...scope.projects]);
  const periods = [...new Set([...PERIODS.map(String), scope.days])];
  return (
    <div className={styles.scope}>
      <label className={ui.field}>
        Period
        <select
          value={scope.days}
          onChange={(event) => {
            choose((parameters) => {
              parameters.set('days', event.target.value);
            });
          }}
        >
          {periods.map((days) => (
            <option key={days} value={days}>
              Last {days} days
            </option>
          ))}
        </select>
      </label>
      {keys.size > 1 && (
        <fieldset className={styles.projects} aria-labelledby={legend} aria-describedby={hint}>
          <legend id={legend}>Projects</legend>
          {[...keys].map((key) => (
            <label key={key}>
              <input
                type="checkbox"
                checked={scope.projects.includes(key)}
                onChange={(event) => {
                  const chosen = event.target.checked
                    ? [...scope.projects, key]
                    : scope.projects.filter((other) => other !== key);
                  choose((parameters) => {
                    parameters.delete('project');
                    chosen.forEach((project) => {
                      parameters.append('project', project);
                    });
                  });
                }}
              />
              {projectName(key)}
            </label>
          ))}
          <span id={hint} className={ui.hint}>
            {scope.projects.length === 0 ? 'None is chosen, so all of yours count.' : 'Also for the work and iterations below.'}
          </span>
        </fieldset>
      )}
    </div>
  );
}

/** The filters of the list of work items, which finds exactly what each number counts. */
const COLUMNS = [
  { column: 'working', words: 'being worked on', statuses: { NOT_STARTED: 'RECEIVED', STAGE: 'IN_PROGRESS', DELIVERY: 'DELIVERING' } },
  { column: 'waiting', words: 'waiting for a person', statuses: { STAGE: 'AWAITING_APPROVAL', REVIEW: 'IN_REVIEW' } },
  { column: 'blocked', words: 'blocked', statuses: { NOT_STARTED: 'BLOCKED', STAGE: 'BLOCKED' } },
  { column: 'paused', words: 'paused', statuses: { NOT_STARTED: 'PAUSED', STAGE: 'PAUSED' } },
] as const;

function Stages({ overview, projects }: { overview: Overview; projects: string[] }) {
  if (overview.open === 0) {
    return <p>No work is open.</p>;
  }
  const most = Math.max(...overview.stages.map(total));
  return (
    <div className={ui.stack}>
      <p>
        {plural(overview.open, 'open work item')}. {plural(overview.awaitingDecision, 'waits', 'wait')} for a decision in
        the factory, by whoever may decide it.
      </p>
      <ul className={ui.list}>
        {overview.stages.map((row) => (
          <li key={`${row.place} ${row.stage ?? ''}`}>
            <Place row={row} most={most} projects={projects} />
          </li>
        ))}
      </ul>
    </div>
  );
}

function total(row: StageCount): number {
  return row.working + row.waiting + row.blocked + row.paused;
}

function Place({ row, most, projects }: { row: StageCount; most: number; projects: string[] }) {
  const name = row.stage ?? describe('place', row.place).words;
  return (
    <>
      <div className={styles.place}>
        <strong>{name}</strong>
        <span className={ui.muted}>{total(row)}</span>
      </div>
      <div className={styles.bar} aria-hidden="true">
        {COLUMNS.map(({ column }) => (
          <span key={column} className={styles[column]} style={{ width: `${String((100 * row[column]) / most)}%` }} />
        ))}
      </div>
      <div className={styles.counts}>
        {COLUMNS.filter(({ column }) => row[column] > 0).map(({ column, words, statuses }) => {
          const status = Object.entries(statuses).find(([place]) => place === row.place)?.[1];
          const text = `${String(row[column])} ${words}`;
          // A place that only a newer server has cannot be filtered here.
          return status === undefined ? (
            <span key={column}>{text}</span>
          ) : (
            <Link key={column} to={`/work-items${search(filterOf(row, status), projects)}`}>
              {text}
              <span className="visually-hidden">: {name}</span>
            </Link>
          );
        })}
      </div>
    </>
  );
}

function filterOf(row: StageCount, status: string): [string, string][] {
  const place: [string, string][] =
    row.stage !== null ? [['stage', row.stage]] : row.place === 'NOT_STARTED' ? [['started', 'false']] : [];
  return [...place, ['status', status]];
}

function NewestWork({ projects }: { projects: string[] }) {
  const open = OPEN_STATUSES.map((status): [string, string] => ['status', status]);
  const page = useQuery(queries.workItems(search([...open, ['limit', NEWEST]], projects)));
  return (
    <Card title="Newest open work">
      <Loaded query={page}>
        {({ items }) =>
          items.length === 0 ? (
            <p>No work is open.</p>
          ) : (
            <ul className={ui.list}>
              {items.map((workItem) => (
                <li key={workItem.id}>
                  <WorkItemRow workItem={workItem} />
                </li>
              ))}
            </ul>
          )
        }
      </Loaded>
      <p>
        <Link to={`/work-items${search(open, projects)}`}>All open work items</Link>
      </p>
    </Card>
  );
}

/** Those that run or are stopped; they reach across projects, so a choice of projects hides none. */
function Campaigns({ campaigns }: { campaigns: CampaignSummary[] }) {
  if (campaigns.length === 0) {
    return <p>No campaign is running.</p>;
  }
  return (
    <ul className={ui.list}>
      {campaigns.map((campaign) => (
        <li key={campaign.id}>
          <CampaignRow campaign={campaign} />
        </li>
      ))}
    </ul>
  );
}

function ActiveIterations({ iterations }: { iterations: ActiveIteration[] }) {
  if (iterations.length === 0) {
    return <p>No iteration is active.</p>;
  }
  return (
    <ul className={ui.list}>
      {iterations.map((iteration) => {
        const name = `Iteration ${String(iteration.number)}`;
        const delivered = `${String(iteration.finished)} of ${plural(iteration.committed, 'requirement')} delivered`;
        return (
          <li key={`${iteration.project} ${String(iteration.number)}`} className={styles.todo}>
            <Link to={`/projects/${iteration.project}/iterations/${String(iteration.number)}`}>
              <strong>{name}</strong>
            </Link>{' '}
            <span className={ui.muted}>{projectName(iteration.project)}</span>
            <p>{iteration.goal === '' ? <Missing why="No goal" /> : <Untrusted text={iteration.goal} />}</p>
            <progress
              className={styles.progress}
              aria-label={`${name}, ${projectName(iteration.project)}: ${delivered}`}
              value={iteration.finished}
              max={Math.max(1, iteration.committed)}
            />
            <div className={ui.muted}>
              {delivered} · time until <Moment at={iteration.endsAt} />
            </div>
          </li>
        );
      })}
    </ul>
  );
}
