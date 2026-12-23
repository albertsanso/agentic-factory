/**
 * Reads a patch as Git writes it into its files, strictly: what is not understood is an error and never left out, as
 * people approve what they see here. Hunks are only checked and kept as text; they are taken apart when a file is
 * opened, so that a large change stays usable.
 */

export interface FileChange {
  /** As Git names it; for a rename the new one. */
  path: string;
  /** The former path of a renamed or copied file. */
  from: string | null;
  kind: 'added' | 'deleted' | 'renamed' | 'copied' | 'modified';
  binary: boolean;
  oldMode: string | null;
  newMode: string | null;
  added: number;
  removed: number;
  /** Every hunk, without the header of the file; empty for none. */
  hunks: string;
}

export class UnreadablePatch extends Error {
  constructor(line: number, why: string) {
    super(`Line ${String(line)} of the change: ${why}.`);
    this.name = 'UnreadablePatch';
  }
}

const HUNK = /^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@/;

/** Bytes that are not UTF-8 come out as the replacement character, which is visible. */
export function decode(bytes: Uint8Array): string {
  return new TextDecoder('utf-8', { ignoreBOM: true }).decode(bytes);
}

export function readPatch(patch: string): FileChange[] {
  return new Reader(patch).files();
}

class Reader {
  private readonly text: string;
  private position = 0;
  private number = 1;

  constructor(text: string) {
    this.text = text;
  }

  files(): FileChange[] {
    const files: FileChange[] = [];
    while (!this.atEnd()) {
      files.push(this.file());
    }
    return files;
  }

  private file(): FileChange {
    const first = this.peek();
    if (!first.startsWith('diff --git ')) {
      this.fail('expected the start of a file');
    }
    this.next();
    const file: FileChange = {
      path: '',
      from: null,
      kind: 'modified',
      binary: false,
      oldMode: null,
      newMode: null,
      added: 0,
      removed: 0,
      hunks: '',
    };
    let path: string | null = null;
    while (!this.atEnd()) {
      const line = this.peek();
      if (line.startsWith('diff --git ') || line.startsWith('@@ ')) {
        break;
      }
      if (line.startsWith('old mode ')) {
        file.oldMode = line.slice(9);
      } else if (line.startsWith('new mode ')) {
        file.newMode = line.slice(9);
      } else if (line.startsWith('new file mode ')) {
        file.kind = 'added';
        file.newMode = line.slice(14);
      } else if (line.startsWith('deleted file mode ')) {
        file.kind = 'deleted';
        file.oldMode = line.slice(18);
      } else if (line.startsWith('rename from ')) {
        file.kind = 'renamed';
        file.from = this.name(line.slice(12));
      } else if (line.startsWith('copy from ')) {
        file.kind = 'copied';
        file.from = this.name(line.slice(10));
      } else if (line.startsWith('rename to ')) {
        path = this.name(line.slice(10));
      } else if (line.startsWith('copy to ')) {
        path = this.name(line.slice(8));
      } else if (line.startsWith('--- ')) {
        path = this.side(line.slice(4), 'a/') ?? path;
      } else if (line.startsWith('+++ ')) {
        path = this.side(line.slice(4), 'b/') ?? path;
      } else if (line.startsWith('Binary files ')) {
        file.binary = true;
      } else if (line === 'GIT binary patch') {
        file.binary = true;
        this.next();
        this.skipBinary();
        continue;
      } else if (!/^(index|similarity index|dissimilarity index) /.test(line)) {
        this.fail('unknown header');
      }
      this.next();
    }
    file.path = path ?? this.nameInFirstLine(first.slice(11));
    this.readHunks(file);
    return file;
  }

  private readHunks(file: FileChange) {
    const start = this.position;
    while (!this.atEnd()) {
      const line = this.peek();
      if (line.startsWith('diff --git ')) {
        break;
      }
      const match = HUNK.exec(line);
      if (match === null || file.binary) {
        this.fail('expected a hunk or the next file');
      }
      this.next();
      let removed = Number(match[2] ?? 1);
      let added = Number(match[4] ?? 1);
      while (removed > 0 || added > 0) {
        if (this.atEnd()) {
          this.fail('the change ends within a hunk');
        }
        // An empty line is an empty line of context whose blank got lost.
        const sign = this.text[this.position] ?? '';
        if (sign === '+') {
          added--;
          file.added++;
        } else if (sign === '-') {
          removed--;
          file.removed++;
        } else if (sign === ' ' || sign === '\n') {
          added--;
          removed--;
        } else if (sign !== '\\') {
          this.fail('unknown line in a hunk');
        }
        if (added < 0 || removed < 0) {
          this.fail('the hunk has more lines than it says');
        }
        this.next();
      }
      while (!this.atEnd() && this.text[this.position] === '\\') {
        this.next();
      }
    }
    file.hunks = this.text.slice(start, this.position);
  }

  /** Its lines are encoded without blanks, so none can look like the start of a file. */
  private skipBinary() {
    while (!this.atEnd() && !this.peek().startsWith('diff --git ')) {
      this.next();
    }
  }

  /** The path in a line with {@code ---} or {@code +++}; null for {@code /dev/null}. */
  private side(value: string, prefix: string): string | null {
    // Git ends a name with blanks by a tab.
    const name = this.name(value.endsWith('\t') ? value.slice(0, -1) : value);
    if (name === '/dev/null') {
      return null;
    }
    if (!name.startsWith(prefix)) {
      this.fail('a path without its prefix');
    }
    return name.slice(2);
  }

  /** Only for a file without hunks and without a new name: both names are the same then. */
  private nameInFirstLine(names: string): string {
    if (names.startsWith('"')) {
      let end = 1;
      while (end < names.length && names[end] !== '"') {
        end += names[end] === '\\' ? 2 : 1;
      }
      return this.name(names.slice(0, end + 1)).slice(2);
    }
    const half = (names.length - 1) / 2;
    const [first, second] = [names.slice(2, half), names.slice(half + 3)];
    if (!Number.isInteger(half) || first !== second) {
      this.fail('the names of the file differ');
    }
    return first;
  }

  /** Git quotes names as C does, with the bytes of other characters as octal numbers. */
  private name(value: string): string {
    if (!value.startsWith('"')) {
      return value;
    }
    if (value.length < 2 || !value.endsWith('"')) {
      this.fail('a quoted name without an end');
    }
    const bytes: number[] = [];
    const encoder = new TextEncoder();
    const inside = value.slice(1, -1);
    for (let i = 0; i < inside.length; ) {
      if (inside[i] !== '\\') {
        const character = String.fromCodePoint(inside.codePointAt(i) ?? 0);
        bytes.push(...encoder.encode(character));
        i += character.length;
        continue;
      }
      const octal = /^[0-3][0-7]{2}/.exec(inside.slice(i + 1, i + 4));
      if (octal !== null) {
        bytes.push(parseInt(octal[0], 8));
        i += 4;
        continue;
      }
      const escaped = 'abtnvfr'.indexOf(inside[i + 1] ?? ' ');
      if (escaped >= 0) {
        bytes.push(7 + escaped);
      } else if (inside[i + 1] === '"' || inside[i + 1] === '\\') {
        bytes.push(inside.charCodeAt(i + 1));
      } else {
        this.fail('an unknown escape in a name');
      }
      i += 2;
    }
    return decode(new Uint8Array(bytes));
  }

  private atEnd(): boolean {
    return this.position >= this.text.length;
  }

  private lineEnd(): number {
    const end = this.text.indexOf('\n', this.position);
    return end < 0 ? this.text.length : end;
  }

  private peek(): string {
    return this.text.slice(this.position, this.lineEnd());
  }

  private next() {
    this.position = this.lineEnd() + 1;
    this.number++;
  }

  private fail(why: string): never {
    throw new UnreadablePatch(this.number, why);
  }
}
