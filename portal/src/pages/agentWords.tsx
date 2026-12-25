import type { AgentCanary, AgentInUse, AgentScore } from '../api/types';
import { Chip, Missing, Status } from '../components/Status';
import { Untrusted } from '../components/Untrusted';
import { Moment, plural, usd } from '../components/values';

/** Such as "83% of 36 runs". Without a score it says why, and never zero. */
export function Score({ score }: { score: AgentScore }) {
  if (score.passed === null || score.graded === null || score.at === null) {
    return (
      <Missing
        why={
          score.missing === 'NO_SUITE'
            ? 'No score: the role has no suite'
            : score.missing === 'NOT_EVALUATED'
              ? 'No score: never evaluated to the end'
              : 'No score'
        }
      />
    );
  }
  return (
    <span>
      {score.graded === 0 ? (
        <Missing why="No run could be graded" />
      ) : (
        <>
          <strong>{String(Math.round((100 * score.passed) / score.graded))}%</strong> ({score.passed} of{' '}
          {plural(score.graded, 'run')})
        </>
      )}{' '}
      on <Moment at={score.at} />
    </span>
  );
}

export function AverageCost({ cost }: { cost: AgentInUse['cost'] }) {
  if (cost.averageUsd === null) {
    return (
      <Missing
        why={
          cost.missing === 'NO_WORK_ITEMS'
            ? 'No cost: this role works without work items'
            : `No cost: no work in the last ${String(cost.days)} days`
        }
      />
    );
  }
  return (
    <span>
      {!cost.complete && 'at least '}
      <strong>{usd(cost.averageUsd)}</strong> over {plural(cost.workItems, 'work item')}
      {!cost.complete && (
        <>
          {' '}
          <Missing why="(incomplete: a model had no known price)" />
        </>
      )}
    </span>
  );
}

export function KeepsChanges({ keeps }: { keeps: boolean }) {
  return <>{keeps ? 'Keeps its changes' : 'Reports only'}</>;
}

export function Tools({ tools }: { tools: string[] }) {
  return tools.length === 0 ? <Missing why="No tools" /> : <>{tools.join(', ')}</>;
}

/** Where a version came from: a person is named only if one published it. */
export function Origin({
  settings,
}: {
  settings: { base: string | null; publishedBy: string | null; publishedAt: string; publishReason: string | null };
}) {
  return settings.base === null ? (
    <>
      From a folder, first read <Moment at={settings.publishedAt} />
    </>
  ) : (
    <>
      From the portal, based on {settings.base}, published by {settings.publishedBy} <Moment at={settings.publishedAt} />
      {settings.publishReason !== null && (
        <>
          : “<Untrusted text={settings.publishReason} />”
        </>
      )}
    </>
  );
}

export function StateOf({ version, released, canary }: { version: string; released: string | null; canary: string | null }) {
  return (
    <>
      {version === released && <Status kind="agentState" value="RELEASED" />}
      {version === canary && <Status kind="agentState" value="CANARY" />}
    </>
  );
}

/** What the work of a canary came to, against its limits. */
export function CanaryFigures({ canary }: { canary: AgentCanary }) {
  const { figures, limits } = canary;
  const share = (part: number, of: number) => (of === 0 ? '' : ` (${String(Math.round((100 * part) / of))}%)`);
  return (
    <ul>
      <li>
        {figures.workItems} of the {limits.minWorkItems} work items from which it is judged
      </li>
      <li>
        {figures.blockedWorkItems} blocked{share(figures.blockedWorkItems, figures.workItems)}; it falls back above{' '}
        {limits.maxBlocked}%
      </li>
      <li>
        {figures.failedRuns} of {plural(figures.runs, 'run')} failed{share(figures.failedRuns, figures.runs)}; it falls
        back above {limits.maxFailedRuns}%
      </li>
      <li>
        {figures.averageCostUsd === null ? (
          <Missing why="No cost yet" />
        ) : (
          `${usd(figures.averageCostUsd)} per work item`
        )}
        ; it falls back above {usd(limits.limitUsd)}
      </li>
    </ul>
  );
}

export function EvaluatedChip({ evaluated }: { evaluated: boolean }) {
  return <Chip>{evaluated ? 'Evaluated' : 'Not evaluated'}</Chip>;
}
