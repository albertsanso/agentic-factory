/** One line of the difference of two texts. {@code before} and {@code after} count from 1, null where it is missing. */
export interface Line {
  kind: 'same' | 'removed' | 'added';
  text: string;
  before: number | null;
  after: number | null;
}

/**
 * The most pairs of lines that are compared: about 5,500 changed lines on both sides, in well under a second. Beyond it,
 * what lies between the common start and end counts as replaced as a whole, which is right and only less exact.
 */
const MOST_PAIRS = 30_000_000;

/** The lines that were removed, added or kept, in order. A changed line is a removed one followed by an added one. */
export function lineDifference(before: string, after: string): Line[] {
  const old = split(before);
  const now = split(after);
  let start = 0;
  while (start < old.length && start < now.length && old[start] === now[start]) {
    start++;
  }
  let end = 0;
  while (
    end < old.length - start &&
    end < now.length - start &&
    old[old.length - 1 - end] === now[now.length - 1 - end]
  ) {
    end++;
  }
  const lines: Line[] = [];
  const same = (i: number, j: number) => lines.push({ kind: 'same', text: old[i] ?? '', before: i + 1, after: j + 1 });
  const removed = (i: number) => lines.push({ kind: 'removed', text: old[i] ?? '', before: i + 1, after: null });
  const added = (j: number) => lines.push({ kind: 'added', text: now[j] ?? '', before: null, after: j + 1 });

  for (let i = 0; i < start; i++) {
    same(i, i);
  }
  const rows = old.length - start - end;
  const columns = now.length - start - end;
  const common = rows * columns > MOST_PAIRS ? null : commonLengths(old, now, start, rows, columns);
  let i = 0;
  let j = 0;
  while (i < rows || j < columns) {
    if (common !== null && i < rows && j < columns && old[start + i] === now[start + j]) {
      same(start + i++, start + j++);
    } else if (i < rows && (j === columns || common === null || at(common, i + 1, j) >= at(common, i, j + 1))) {
      removed(start + i++);
    } else {
      added(start + j++);
    }
  }
  for (let k = end; k > 0; k--) {
    same(old.length - k, now.length - k);
  }
  return lines;

  function at(lengths: Uint16Array, row: number, column: number): number {
    return lengths[row * (columns + 1) + column] ?? 0;
  }
}

/** For each pair of positions in the middle, how many lines the rests of both texts have in common, in order. */
function commonLengths(old: string[], now: string[], start: number, rows: number, columns: number): Uint16Array {
  // Numbers compare faster than texts.
  const numbers = new Map<string, number>();
  const number = (text: string) => {
    const known = numbers.get(text) ?? numbers.size;
    numbers.set(text, known);
    return known;
  };
  const left = Int32Array.from({ length: rows }, (_, i) => number(old[start + i] ?? ''));
  const right = Int32Array.from({ length: columns }, (_, j) => number(now[start + j] ?? ''));
  const width = columns + 1;
  const lengths = new Uint16Array((rows + 1) * width);
  for (let i = rows - 1; i >= 0; i--) {
    const row = i * width;
    for (let j = columns - 1; j >= 0; j--) {
      lengths[row + j] =
        left[i] === right[j]
          ? (lengths[row + width + j + 1] ?? 0) + 1
          : Math.max(lengths[row + width + j] ?? 0, lengths[row + j + 1] ?? 0);
    }
  }
  return lengths;
}

/** Without the empty line that a line break at the end would make. An empty text has no line. */
function split(text: string): string[] {
  if (text === '') {
    return [];
  }
  const lines = text.split('\n');
  if (lines[lines.length - 1] === '') {
    lines.pop();
  }
  return lines;
}

/** Changed lines with those around them, or a number of lines that are left out. */
export type Piece = { lines: Line[] } | { unchanged: number };

/** Leaves out what is more than {@code around} lines from any change. */
export function pieces(lines: Line[], around = 3): Piece[] {
  const shown = new Uint8Array(lines.length);
  lines.forEach((line, index) => {
    if (line.kind !== 'same') {
      shown.fill(1, Math.max(0, index - around), index + around + 1);
    }
  });
  const found: Piece[] = [];
  let from = 0;
  while (from < lines.length) {
    let to = from;
    while (to < lines.length && shown[to] === shown[from]) {
      to++;
    }
    found.push(shown[from] === 1 ? { lines: lines.slice(from, to) } : { unchanged: to - from });
    from = to;
  }
  return found;
}
