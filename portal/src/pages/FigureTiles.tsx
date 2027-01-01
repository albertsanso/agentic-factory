import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { queries } from '../api/queries';
import type { DeliveryFigures, FigureChange } from '../api/types';
import { Loaded } from '../components/Card';
import { Missing, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { duration, Money, Moment, plural, usd } from '../components/values';
import styles from './Dashboard.module.css';
import { FIGURES, type Scope, search } from './reporting';

/** The key figures of the period, each compared with the one before. They are not polled. */
export function FigureTiles({ scope }: { scope: Scope }) {
  const figures = useQuery(queries.deliveryFigures(search([['days', scope.days]], scope.projects)));
  return (
    <div className={ui.stack}>
      <Loaded query={figures}>{(found) => <Tiles found={found} scope={scope} />}</Loaded>
      <div className={ui.actions}>
        <button
          type="button"
          className={ui.button}
          disabled={figures.isFetching}
          onClick={() => {
            void figures.refetch();
          }}
        >
          Calculate again
        </button>
        {figures.data !== undefined && (
          <span className={ui.muted} role="status">
            Calculated for the time until <Moment at={figures.data.until} />
          </span>
        )}
      </div>
    </div>
  );
}

function Tiles({ found, scope }: { found: DeliveryFigures; scope: Scope }) {
  const { leadTime, acceptance, cost, timeToProduction } = found;
  const common = { found, scope };
  return (
    <div className={styles.tiles}>
      <Tile
        {...common}
        figure="lead-time"
        count={leadTime.count}
        counted={plural(leadTime.count, 'finished work item')}
        none="No work was finished"
        value={leadTime.medianSeconds === null ? null : duration(leadTime.medianSeconds)}
        change={leadTime.change}
        now={leadTime.medianSeconds}
        show={duration}
        less="shorter"
        more="longer"
      />
      <Tile
        {...common}
        figure="time-to-production"
        count={timeToProduction.count}
        counted={plural(timeToProduction.count, 'work item in production', 'work items in production')}
        none="No deployment to production is known"
        value={timeToProduction.medianSeconds === null ? null : duration(timeToProduction.medianSeconds)}
        change={timeToProduction.change}
        now={timeToProduction.medianSeconds}
        show={duration}
        less="shorter"
        more="longer"
      />
      <Tile
        {...common}
        figure="acceptance"
        count={acceptance.count}
        counted={plural(acceptance.count, 'pull request')}
        none="No pull request was counted"
        value={acceptance.share === null ? null : percent(acceptance.share)}
        change={acceptance.change}
        now={acceptance.share}
        show={percent}
        showDifference={(difference) => `${String(Math.round(difference * 1000) / 10)} points`}
        less="lower"
        more="higher"
      >
        {acceptance.notReviewed > 0 && (
          <p className={ui.muted}>
            {plural(acceptance.notReviewed, 'pull request that the factory merged is', 'pull requests that the factory merged are')}{' '}
            left out: nobody reviewed {acceptance.notReviewed === 1 ? 'it' : 'them'}.
          </p>
        )}
        {acceptance.unknown > 0 && (
          <p className={ui.muted}>
            {plural(acceptance.unknown, 'merged pull request is', 'merged pull requests are')} left out: it is not known
            whether people committed to {acceptance.unknown === 1 ? 'it' : 'them'}.
          </p>
        )}
      </Tile>
      <Tile
        {...common}
        figure="cost"
        count={cost.count}
        counted={plural(cost.count, 'merged pull request')}
        none="No pull request was merged"
        value={
          cost.averageUsd === null ? null : (
            <>
              {!cost.complete && <small>at least </small>}
              {usd(cost.averageUsd)}
            </>
          )
        }
        change={cost.change}
        now={cost.averageUsd}
        show={usd}
        less="less"
        more="more"
      >
        {cost.averageUsd !== null && !cost.complete && (
          <p>
            <Missing why="A model had no known price, so the real cost is higher." />
          </p>
        )}
        {cost.cameToNothing.count > 0 && (
          <p className={ui.muted}>
            Not in it: {plural(cost.cameToNothing.count, 'cancelled work item')} for{' '}
            <Money cost={cost.cameToNothing.cost} none="No cost" />
          </p>
        )}
      </Tile>
    </div>
  );
}

function percent(share: number): string {
  return `${String(Math.round(share * 1000) / 10)} %`;
}

function Tile({
  figure,
  found,
  scope,
  count,
  counted,
  none,
  value,
  change,
  now,
  show,
  showDifference = show,
  less,
  more,
  children,
}: {
  figure: string;
  found: DeliveryFigures;
  scope: Scope;
  count: number;
  counted: string;
  /** Why there is no value. */
  none: string;
  value: React.ReactNode;
  change: FigureChange;
  now: number | null;
  show: (value: number) => string;
  showDifference?: (difference: number) => string;
  less: string;
  more: string;
  children?: React.ReactNode;
}) {
  const { name, measures } = FIGURES[figure] ?? { name: figure, measures: '' };
  // With the end of these figures, so that a merge meanwhile does not change what is behind them.
  const list = search(
    [
      ['figure', figure],
      ['days', String(found.days)],
      ['until', found.until],
    ],
    scope.projects,
  );
  return (
    <section className={styles.tile} aria-label={name}>
      <h3>{name}</h3>
      <div className={value === null ? undefined : styles.value}>{value ?? <Missing why={`${none} in this time`} />}</div>
      <Comparison
        change={change}
        days={found.days}
        now={now}
        words={(difference, previous) =>
          `${showDifference(Math.abs(difference))} ${difference < 0 ? less : more} than ${show(previous)}`
        }
      />
      {count > 0 && (
        <div>
          <Link to={`/figures${list}`}>
            Based on {counted}
            <span className="visually-hidden">: {name}</span>
          </Link>
        </div>
      )}
      {children}
      <p className={ui.muted}>{measures}</p>
    </section>
  );
}

/** Whether a change is better or worse comes from the API, and is said in words. */
function Comparison({
  change,
  days,
  now,
  words,
}: {
  change: FigureChange;
  days: number;
  now: number | null;
  words: (difference: number, previous: number) => string;
}) {
  const before = `the ${String(days)} days before`;
  if (change.verdict === null || change.previous === null || now === null) {
    return change.reason === 'NO_DATA' ? null : <Missing why={notCompared(change.reason, before)} />;
  }
  return (
    <div className={ui.chips}>
      <Status kind="verdict" value={change.verdict} />
      <span className={ui.muted}>
        {change.verdict === 'EQUAL' ? `as in ${before}` : `${words(now - change.previous, change.previous)} in ${before}`}
      </span>
    </div>
  );
}

function notCompared(reason: string | null, before: string): string {
  switch (reason) {
    case 'NO_PREVIOUS_DATA':
      return `Nothing to compare with: ${before} have no data`;
    case 'LOWER_BOUND':
      return `Not compared with ${before}: a model had no known price`;
    default:
      return `Not compared with ${before}`;
  }
}
