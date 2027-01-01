import { useQuery } from '@tanstack/react-query';
import { queries } from '../api/queries';
import type { AgentCanary, CanaryComparison, ComparisonSide } from '../api/types';
import { Loaded } from '../components/Card';
import { describe, Missing, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { duration, Moment, plural, usd } from '../components/values';
import styles from './Agents.module.css';
import { CanaryFigures, EvaluatedChip } from './agentWords';

/** One canary: what it is, how it does, and how that compares with the version that it would replace. */
export function Canary({ role, canary }: { role: string; canary: AgentCanary }) {
  return (
    <div className={ui.stack}>
      <div className={ui.chips}>
        <Status kind="canary" value={canary.status} />
        <EvaluatedChip evaluated={canary.evaluated} />
      </div>
      <p>
        It gets the new work of {canary.repositories.join(', ')} since <Moment at={canary.startedAt} />, started by{' '}
        {canary.startedBy}
        {canary.reason !== null && (
          <>
            : “<Untrusted text={canary.reason} />”
          </>
        )}
        {canary.endedAt !== null && <Ending canary={canary} at={canary.endedAt} />}
      </p>
      <CanaryFigures canary={canary} />
      <Comparison role={role} canary={canary.id} />
    </div>
  );
}

function Ending({ canary, at }: { canary: AgentCanary; at: string }) {
  return (
    <>
      . It ended <Moment at={at} />
      {canary.endedBy !== null && ` by ${canary.endedBy}`}
      {canary.exceeded !== null && `: ${describe('exceeded', canary.exceeded).words}`}
      {canary.endReason !== null && (
        <>
          : “<Untrusted text={canary.endReason} />”
        </>
      )}
    </>
  );
}

function Comparison({ role, canary }: { role: string; canary: string }) {
  const comparison = useQuery(queries.canaryComparison(role, canary));
  return (
    <section aria-label="Comparison with the version that it would replace" className={ui.stack}>
      <Loaded query={comparison}>{(data) => <Compared comparison={data} />}</Loaded>
      <div>
        <button
          type="button"
          className={ui.button}
          disabled={comparison.isFetching}
          onClick={() => void comparison.refetch()}
        >
          Compare again
        </button>
      </div>
    </section>
  );
}

/** No colour and no word says which is better: the reader decides, and small numbers say little. */
function Compared({ comparison }: { comparison: CanaryComparison }) {
  const { canary, baseline, difference, minWorkItems } = comparison;
  return (
    <>
      {comparison.tooFew ? (
        <p className={ui.notice}>
          <strong>Too few results to compare.</strong> Each side needs {plural(minWorkItems, 'work item')} that ended: the
          canary has {canary.workItems}, and {baseline.version ?? 'the version before'} has {baseline.workItems}.
        </p>
      ) : (
        <p className={ui.notice}>
          Small differences can be chance: with tens of work items, even 10 points of acceptance say little.
        </p>
      )}
      <table className={styles.table}>
        <thead>
          <tr>
            <th scope="col">Per work item that ended</th>
            <th scope="col">Canary {canary.version}</th>
            <th scope="col">{baseline.version ?? 'No version'} before</th>
            <th scope="col">Difference</th>
          </tr>
        </thead>
        <tbody>
          <Row name="Work" canary={<Work side={canary} />} baseline={<Work side={baseline} />} difference="" />
          <Row
            name="Accepted without changes"
            canary={<Accepted side={canary} />}
            baseline={<Accepted side={baseline} />}
            difference={signed(difference.acceptedShare, (share) => `${tenths(100 * share)} points`)}
          />
          <Row
            name="Rework rounds"
            canary={<Rounds side={canary} />}
            baseline={<Rounds side={baseline} />}
            difference={signed(difference.reworkRounds, (rounds) => String(rounds))}
          />
          <Row
            name="Cost of the role"
            canary={<Cost side={canary} />}
            baseline={<Cost side={baseline} />}
            difference={signed(difference.costUsd, usd)}
          />
          <Row
            name="Run time of the role"
            canary={<RunTime side={canary} />}
            baseline={<RunTime side={baseline} />}
            difference={signed(difference.runSeconds, duration)}
          />
        </tbody>
      </table>
      <p className={ui.muted}>
        The version before is the one that was released when the canary started, with work that began in the same
        repositories in the 90 days before. Only work that has ended counts. Rework rounds count for the whole work item,
        whichever role caused them.
      </p>
    </>
  );
}

function Row({
  name,
  canary,
  baseline,
  difference,
}: {
  name: string;
  canary: React.ReactNode;
  baseline: React.ReactNode;
  /** Null if it cannot be told. */
  difference: string | null;
}) {
  return (
    <tr>
      <th scope="row">{name}</th>
      <td data-label="Canary">{canary}</td>
      <td data-label="Before">{baseline}</td>
      {difference === '' ? <td /> : <td data-label="Difference">{difference ?? <Missing why="Cannot be told" />}</td>}
    </tr>
  );
}

function Work({ side }: { side: ComparisonSide }) {
  return (
    <>
      {side.missing === null ? (
        <strong>{plural(side.workItems, 'work item')}</strong>
      ) : (
        <Missing why={side.version === null ? 'No version was released then' : 'It did no work here in this time'} />
      )}
      <div className={ui.muted}>
        <Moment at={side.from} /> to <Moment at={side.until} />
        {side.open > 0 && `; ${String(side.open)} still open, not counted`}
        {side.cancelled > 0 && `; ${String(side.cancelled)} cancelled, not counted`}
      </div>
    </>
  );
}

function Accepted({ side }: { side: ComparisonSide }) {
  const { count, accepted, unknown, notReviewed, share } = side.accepted;
  return (
    <>
      {share === null ? (
        <Missing why="No pull request was merged or closed" />
      ) : (
        `${tenths(100 * share)}% (${String(accepted)} of ${String(count)})`
      )}
      {unknown > 0 && <div className={ui.muted}>{unknown} left out: not known whether people changed them</div>}
      {notReviewed > 0 && <div className={ui.muted}>{notReviewed} left out: merged by the factory, not reviewed</div>}
    </>
  );
}

function Rounds({ side }: { side: ComparisonSide }) {
  return side.reworkRounds === null ? <Missing why="No work" /> : <>{side.reworkRounds}</>;
}

function Cost({ side }: { side: ComparisonSide }) {
  const { averageUsd, complete } = side.cost;
  if (averageUsd === null) {
    return <Missing why="No work" />;
  }
  return complete ? (
    <>{usd(averageUsd)}</>
  ) : (
    <>
      at least {usd(averageUsd)} <Missing why="(incomplete: a model had no known price)" />
    </>
  );
}

function RunTime({ side }: { side: ComparisonSide }) {
  const { averageSeconds, untimedRuns } = side.runTime;
  return (
    <>
      {averageSeconds === null ? (
        <Missing why={side.workItems === 0 ? 'No work' : 'Not recorded'} />
      ) : (
        duration(averageSeconds)
      )}
      {untimedRuns > 0 && (
        <div className={ui.muted}>
          work with {plural(untimedRuns, 'run')} left out: they ended before run times were recorded
        </div>
      )}
    </>
  );
}

/** With its sign, as a difference is nothing without it. */
function signed(value: number | null, words: (value: number) => string): string | null {
  if (value === null) {
    return null;
  }
  return value === 0 ? 'none' : `${value > 0 ? '+' : '−'}${words(Math.abs(value))}`;
}

function tenths(value: number): string {
  return String(Math.round(value * 10) / 10);
}
