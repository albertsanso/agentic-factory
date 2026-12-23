import type { UseQueryResult } from '@tanstack/react-query';
import { useId } from 'react';
import { Problem } from './Problem';
import ui from './ui.module.css';

export function Card({
  title,
  waiting = false,
  children,
}: {
  title: string;
  /** Whether a person must act here. */
  waiting?: boolean;
  children: React.ReactNode;
}) {
  const heading = useId();
  return (
    <section className={waiting ? ui.waiting : ui.card} aria-labelledby={heading}>
      <h2 id={heading}>{title}</h2>
      {children}
    </section>
  );
}

/** What was loaded stays while it is asked for again, also if that fails: the shell says since when it is old. */
export function Loaded<T>({ query, children }: { query: UseQueryResult<T>; children: (data: T) => React.ReactNode }) {
  if (query.data !== undefined) {
    return children(query.data);
  }
  return query.error === null ? <p role="status">Loading…</p> : <Problem error={query.error} />;
}
