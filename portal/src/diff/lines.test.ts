import { describe, expect, it } from 'vitest';
import { type Line, lineDifference, pieces } from './lines';

const SIGNS = { same: ' ', removed: '-', added: '+' };

function difference(before: string, after: string): string[] {
  return lineDifference(before, after).map(({ kind, text }) => `${SIGNS[kind]}${text}`);
}

/** What each side has must come out again, whatever the difference is. */
function side(lines: Line[], without: Line['kind']): string[] {
  return lines.filter(({ kind }) => kind !== without).map(({ text }) => text);
}

describe('the difference of two texts by line', () => {
  it('finds added, removed and changed lines', () => {
    expect(difference('a\nb\nc\n', 'a\nb\nx\nc\n')).toEqual([' a', ' b', '+x', ' c']);
    expect(difference('a\nb\nc\n', 'a\nc\n')).toEqual([' a', '-b', ' c']);
    expect(difference('a\nb\nc\n', 'a\nB\nc\n')).toEqual([' a', '-b', '+B', ' c']);
    expect(difference('a\nb\nc\nd\n', 'b\nX\nd\ne\n')).toEqual(['-a', ' b', '-c', '+X', ' d', '+e']);
  });

  it('numbers the lines of both sides', () => {
    expect(lineDifference('a\nb', 'x\na\nb').map(({ before, after }) => [before, after])).toEqual([
      [null, 1],
      [1, 2],
      [2, 3],
    ]);
  });

  it('finds nothing in equal texts, and all of a text that is empty on the other side', () => {
    expect(difference('a\nb\n', 'a\nb\n')).toEqual([' a', ' b']);
    expect(difference('', '')).toEqual([]);
    expect(difference('', 'a\nb\n')).toEqual(['+a', '+b']);
    expect(difference('a\nb\n', '')).toEqual(['-a', '-b']);
  });

  it('keeps empty lines, repeated lines and a carriage return', () => {
    expect(difference('a\n\n\nb', 'a\n\nb')).toEqual([' a', ' ', '- ', ' b'].map((line) => line.replace('- ', '-')));
    expect(difference('a\r\nb', 'a\nb')).toEqual(['-a\r', '+a', ' b']);
  });

  it('compares 5,000 lines within a second', () => {
    const before = Array.from({ length: 5_000 }, (_, i) => `line ${String(i)} ${String((i * 7919) % 31)}`);
    // Every third line differs, so that neither the start nor the end can be skipped.
    const after = before.map((line, i) => (i % 3 === 0 ? `${line} changed` : line));
    const started = performance.now();
    const lines = lineDifference(before.join('\n'), after.join('\n'));
    expect(performance.now() - started).toBeLessThan(1_000);
    expect(lines.filter(({ kind }) => kind === 'same')).toHaveLength(3_333);
    expect(side(lines, 'added')).toEqual(before);
    expect(side(lines, 'removed')).toEqual(after);
  });

  it('takes what is too much to compare as replaced', () => {
    const before = ['first', ...Array.from({ length: 6_000 }, (_, i) => `a${String(i)}`), 'last'];
    const after = ['first', ...Array.from({ length: 6_000 }, (_, i) => `b${String(i)}`), 'last'];
    const lines = lineDifference(before.join('\n'), after.join('\n'));
    expect(side(lines, 'added')).toEqual(before);
    expect(side(lines, 'removed')).toEqual(after);
    expect(lines[0]?.kind).toBe('same');
    expect(lines.at(-1)?.kind).toBe('same');
  });

  it('leaves out what is far from a change', () => {
    const before = Array.from({ length: 20 }, (_, i) => String(i));
    const after = before.with(10, 'x');
    expect(
      pieces(lineDifference(before.join('\n'), after.join('\n')), 2).map((piece) =>
        'lines' in piece ? piece.lines.length : -piece.unchanged,
      ),
    ).toEqual([-8, 6, -7]);
    expect(pieces(lineDifference('a', 'a'))).toEqual([{ unchanged: 1 }]);
    expect(pieces([])).toEqual([]);
  });
});
