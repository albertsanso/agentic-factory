import type { Capacity, Excess, Use } from '../api/types';
import { plural, usd } from '../components/values';
import ui from '../components/ui.module.css';
import styles from './Iterations.module.css';

export function hours(amount: number): string {
  const rounded = Math.round(amount * 10) / 10;
  return `${String(rounded)} ${rounded === 1 ? 'hour' : 'hours'}`;
}

/** What is over the capacity, in words. */
export function excessOf({ resource, used, available }: Excess): string {
  return resource === 'REVIEW_TIME'
    ? `Review time: ${hours(used - available)} too much`
    : resource === 'AGENT_BUDGET'
      ? `Agent budget: ${usd(used - available)} too much`
      : `${resource}: ${String(used)} of ${String(available)}`;
}

/** How much of the capacity the scope uses. The words say what the colour of a bar means. */
export function CapacityUse({ capacity, use }: { capacity: Capacity; use: Use }) {
  return (
    <div className={ui.stack}>
      <p>{plural(use.workItems, 'work item')} to do.</p>
      <Bar
        name="Review time"
        used={use.reviewHours}
        available={capacity.reviewHours}
        show={hours}
        why={`${String(capacity.reviewMinutesPerWorkItem)} minutes for each work item`}
      />
      <Bar
        name="Agent budget"
        used={use.costUsd}
        available={capacity.agentBudgetUsd}
        show={usd}
        why={`${usd(capacity.costPerWorkItemUsd)} for each work item`}
      />
      <p className={ui.muted}>
        Blue fits, red is too much. Both are estimates from the number of work items. The budget limits the plan: what
        stops an agent is the budget of its work item.
      </p>
    </div>
  );
}

function Bar({
  name,
  used,
  available,
  show,
  why,
}: {
  name: string;
  used: number;
  available: number;
  show: (amount: number) => string;
  why: string;
}) {
  const over = used > available;
  const share = over ? 100 : available === 0 ? 0 : (used / available) * 100;
  return (
    <div>
      <div className={ui.row}>
        <strong>{name}</strong>
        <span>
          {show(used)} of {show(available)}{' '}
          <span className={over ? styles.exceeds : styles.fits}>
            {over ? `${show(used - available)} too much` : 'fits'}
          </span>
        </span>
      </div>
      <div className={styles.bar} aria-hidden="true">
        <div className={over ? styles.over : styles.used} style={{ width: `${String(share)}%` }} />
      </div>
      <span className={ui.muted}>{why}</span>
    </div>
  );
}
