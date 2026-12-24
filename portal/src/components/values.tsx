import { useEffect, useState } from 'react';
import { Missing } from './Status';

const MOMENT = new Intl.DateTimeFormat('en-GB', { dateStyle: 'medium', timeStyle: 'short' });
const CLOCK = new Intl.DateTimeFormat('en-GB', { timeStyle: 'medium' });

export function moment(at: string | number): string {
  return MOMENT.format(new Date(at));
}

export function clock(at: number): string {
  return CLOCK.format(at);
}

export function Moment({ at }: { at: string }) {
  return <time dateTime={at}>{moment(at)}</time>;
}

/** Such as "3 h", for how long something has waited. */
export function elapsed(since: string, now: number): string {
  const minutes = Math.max(0, Math.floor((now - Date.parse(since)) / 60_000));
  if (minutes < 60) {
    return `${String(minutes)} min`;
  }
  return minutes < 48 * 60 ? `${String(Math.floor(minutes / 60))} h` : `${String(Math.floor(minutes / 1440))} d`;
}

export function Elapsed({ since }: { since: string }) {
  const [now, setNow] = useState(Date.now);
  useEffect(() => {
    const timer = setInterval(() => {
      setNow(Date.now());
    }, 30_000);
    return () => {
      clearInterval(timer);
    };
  }, []);
  return (
    <time dateTime={since} title={moment(since)}>
      {elapsed(since, now)}
    </time>
  );
}

/** Such as "26 h", for how long something took. */
export function duration(seconds: number): string {
  if (seconds < 60) {
    return `${String(Math.round(seconds))} s`;
  }
  const minutes = seconds / 60;
  if (minutes < 60) {
    return `${String(Math.round(minutes))} min`;
  }
  const hours = minutes / 60;
  return hours < 48 ? `${tenths(hours)} h` : `${tenths(hours / 24)} days`;
}

function tenths(value: number): string {
  return String(Math.round(value * 10) / 10);
}

export function usd(amount: number): string {
  return `$${amount.toFixed(amount !== 0 && Math.abs(amount) < 0.01 ? 4 : 2)}`;
}

/** {@code none} says why there is no figure. One that lacks the price of a call is a lower bound, and says so. */
export function Money({ cost, none }: { cost: { usd: number; complete: boolean } | null; none: string }) {
  if (cost === null) {
    return <Missing why={none} />;
  }
  return cost.complete ? (
    <span>{usd(cost.usd)}</span>
  ) : (
    <span>
      at least {usd(cost.usd)} <Missing why="(incomplete: a model had no known price)" />
    </span>
  );
}

export function plural(count: number, one: string, many = `${one}s`): string {
  return `${String(count)} ${count === 1 ? one : many}`;
}
