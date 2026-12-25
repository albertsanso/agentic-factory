import { useMemo } from 'react';
import type { AgentSettings } from '../api/types';
import { Missing } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { plural } from '../components/values';
import { type Line, lineDifference, pieces } from '../diff/lines';
import styles from './Agents.module.css';

/** What two versions can differ in. Rules, report and changes differ only between versions from folders. */
export interface Comparable extends Pick<
  AgentSettings,
  'model' | 'effort' | 'tools' | 'calls' | 'contextTokens' | 'rules' | 'produces' | 'keepsChanges'
> {
  prompt: string;
}

/** Each setting in words. An empty value is none. */
export function describedSettings(settings: Omit<Comparable, 'prompt'>): [name: string, value: string][] {
  return [
    ['Model', settings.model],
    ['Effort', settings.effort],
    ['Tools', [...settings.tools].sort().join(', ')],
    ['Tool calls of one attempt', String(settings.calls)],
    ['Context pack', settings.contextTokens === 0 ? '' : `at most ${String(settings.contextTokens)} tokens`],
    [
      'Refused calls',
      settings.rules.map((rule) => `${rule.tool} with ${rule.argument} like ${rule.deny.join(' or ')}`).join('; '),
    ],
    ['Report', settings.produces],
    ['Changes', settings.keepsChanges ? 'kept' : 'discarded: only its report is kept'],
  ];
}

/** Every changed setting with both values, and the changed lines of the prompt. */
export function VersionDifference({
  from,
  to,
  fromName,
  toName,
}: {
  from: Comparable;
  to: Comparable;
  fromName: string;
  toName: string;
}) {
  const after = new Map(describedSettings(to));
  const changed = describedSettings(from)
    .map(([name, value]) => ({ name, value, now: after.get(name) ?? '' }))
    .filter(({ value, now }) => value !== now);
  return (
    <div className={ui.stack}>
      {changed.length === 0 ? (
        <p>No setting differs.</p>
      ) : (
        <table className={styles.table}>
          <thead>
            <tr>
              <th scope="col">Setting</th>
              <th scope="col">{fromName}</th>
              <th scope="col">{toName}</th>
            </tr>
          </thead>
          <tbody>
            {changed.map(({ name, value, now }) => (
              <tr key={name}>
                <th scope="row">{name}</th>
                <td data-label={fromName}>{value === '' ? <Missing why="None" /> : <Untrusted text={value} />}</td>
                <td data-label={toName}>{now === '' ? <Missing why="None" /> : <Untrusted text={now} />}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <PromptDifference before={from.prompt} after={to.prompt} />
    </div>
  );
}

function PromptDifference({ before, after }: { before: string; after: string }) {
  const lines = useMemo(() => lineDifference(before, after), [before, after]);
  const added = lines.filter(({ kind }) => kind === 'added').length;
  const removed = lines.filter(({ kind }) => kind === 'removed').length;
  if (added + removed === 0) {
    return <p>{before === after ? 'The prompt is the same.' : 'The prompt differs only in the line break at its end.'}</p>;
  }
  return (
    <section aria-label="Changes of the prompt" className={ui.stack}>
      <p>
        The prompt has {plural(added, 'line')} more and {plural(removed, 'line')} less. A changed line counts as both.
      </p>
      <div className={styles.lines}>
        <table>
          <thead className="visually-hidden">
            <tr>
              <th scope="col">Line before</th>
              <th scope="col">Line after</th>
              <th scope="col">Change</th>
              <th scope="col">Text</th>
            </tr>
          </thead>
          <tbody>
            {pieces(lines).map((piece, index) =>
              'lines' in piece ? (
                piece.lines.map((line) => (
                  <LineRow key={`${String(line.before)} ${String(line.after)}`} line={line} />
                ))
              ) : (
                <tr key={`skipped ${String(index)}`} className={styles.skipped}>
                  <td colSpan={4}>{plural(piece.unchanged, 'line')} the same</td>
                </tr>
              ),
            )}
          </tbody>
        </table>
      </div>
    </section>
  );
}

const KINDS = { same: [' ', ''], added: ['+', 'added'], removed: ['−', 'removed'] } as const;

function LineRow({ line }: { line: Line }) {
  const [sign, words] = KINDS[line.kind];
  return (
    <tr className={line.kind === 'same' ? undefined : styles[line.kind]} data-kind={line.kind}>
      <td className={styles.number}>{line.before}</td>
      <td className={styles.number}>{line.after}</td>
      <td>
        <span aria-hidden="true">{sign}</span>
        <span className="visually-hidden">{words}</span>
      </td>
      <td className={styles.text}>
        <Untrusted text={line.text} />
      </td>
    </tr>
  );
}
