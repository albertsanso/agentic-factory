import { useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router';
import { queries } from '../api/queries';
import type { FigureItem } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { projectName } from '../components/project';
import { Chip, describe, Missing } from '../components/Status';
import ui from '../components/ui.module.css';
import { OutsideLink, Untrusted } from '../components/Untrusted';
import { duration, Money, Moment, plural } from '../components/values';
import { PageHeader } from '../shell/Page';
import styles from './Dashboard.module.css';
import { FIGURES, scopeOf, search } from './reporting';

/** The work items behind one figure, with what each adds to it. */
export function Figures() {
  const [address] = useSearchParams();
  const scope = scopeOf(address);
  const figure = address.get('figure') ?? '';
  const until = address.get('until');
  const known = Object.hasOwn(FIGURES, figure) ? FIGURES[figure] : undefined;
  const work = useQuery(
    queries.figureWork(
      search(
        [
          ['figure', figure],
          ['days', scope.days],
          ...(until === null ? [] : ([['until', until]] satisfies [string, string][])),
        ],
        scope.projects,
      ),
    ),
  );
  return (
    <>
      <PageHeader
        title={known?.name ?? 'Behind a figure'}
        above={<Link to={`/${search([['days', scope.days]], scope.projects)}`}>Dashboard</Link>}
        below={known !== undefined && <p className={ui.muted}>{known.measures}</p>}
      />
      <Card title="Work items, the last to end first">
        <Loaded query={work}>
          {(found) => (
            <div className={ui.stack}>
              <p className={ui.muted}>
                {plural(found.items.length, 'work item')} from <Moment at={found.from} /> until <Moment at={found.until} />
                {scope.projects.length > 0 && ` · ${scope.projects.map(projectName).join(', ')}`}
              </p>
              {found.items.length === 0 ? (
                <p>Nothing was counted in this time.</p>
              ) : (
                <ul className={ui.list}>
                  {found.items.map((item) => (
                    <li key={item.id} className={styles.item}>
                      <Item item={item} />
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}
        </Loaded>
      </Card>
    </>
  );
}

function Item({ item }: { item: FigureItem }) {
  return (
    <>
      <div className={styles.what}>
        <Link to={`/work-items/${item.id}`}>
          <strong>
            <Untrusted text={item.title} />
          </strong>
        </Link>
        <div className={ui.muted}>
          {item.repository} · {projectName(item.project)} · ended <Moment at={item.endedAt} />
          {item.pullRequest !== null && (
            <>
              {' · '}
              <OutsideLink url={item.pullRequest}>Pull request</OutsideLink>
            </>
          )}
        </div>
        {item.reasons.length > 0 && (
          <ul className={styles.reasons} aria-label="Why it was not accepted without changes">
            {item.reasons.map((reason) => (
              <li key={reason}>{describe('notAccepted', reason).words}</li>
            ))}
          </ul>
        )}
      </div>
      <div>
        <Contribution item={item} />
      </div>
    </>
  );
}

function Contribution({ item }: { item: FigureItem }) {
  if (item.accepted !== null) {
    return item.accepted ? <Chip tone="green">Accepted without changes</Chip> : <Chip tone="red">Not accepted without changes</Chip>;
  }
  if (item.leadTimeSeconds !== null) {
    return <strong>{duration(item.leadTimeSeconds)}</strong>;
  }
  return item.cost === null ? <Missing why="No value" /> : <Money cost={item.cost} none="No cost" />;
}
