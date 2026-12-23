import { mkdirSync, renameSync, rmSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { expectAccessible } from '../test/factory';
import { gitPatch, makeExecutable } from '../test/git';
import { Changes, facts, readChange } from './Changes';
import { decode, type FileChange, readPatch, UnreadablePatch } from './patch';

function read(patch: Uint8Array): FileChange[] {
  return readPatch(decode(patch));
}

function write(files: Record<string, string | Uint8Array>) {
  return (directory: string) => {
    for (const [name, content] of Object.entries(files)) {
      const file = join(directory, name);
      mkdirSync(join(file, '..'), { recursive: true });
      writeFileSync(file, content);
    }
  };
}

const nothing = () => undefined;

function lines(count: number, text = 'line'): string {
  return Array.from({ length: count }, (_, index) => `${text} ${String(index)}\n`).join('');
}

describe('reading a patch made by Git', () => {
  it('lists added, changed, deleted, empty and binary files, and those that only change their mode', () => {
    const files = read(
      gitPatch(
        write({ 'changed.txt': 'one\ntwo\n', 'deleted.txt': 'a\nb\n', 'run.sh': 'true\n', 'logo.png': new Uint8Array([0, 1, 2]) }),
        (directory) => {
          write({ 'changed.txt': 'one\n2\n', 'added.txt': 'new\n', 'empty.txt': '', 'logo.png': new Uint8Array([0, 9, 9, 9]) })(directory);
          rmSync(join(directory, 'deleted.txt'));
          makeExecutable(join(directory, 'run.sh'));
        },
      ),
    );

    expect(files.map(({ path, kind, binary, added, removed }) => [path, kind, binary, added, removed])).toEqual([
      ['added.txt', 'added', false, 1, 0],
      ['changed.txt', 'modified', false, 1, 1],
      ['deleted.txt', 'deleted', false, 0, 2],
      ['empty.txt', 'added', false, 0, 0],
      ['logo.png', 'modified', true, 0, 0],
      ['run.sh', 'modified', false, 0, 0],
    ]);
    expect(facts(files.at(-1) as FileChange)).toEqual(['mode changed from 100644 to 100755']);
    expect(facts(files[4] as FileChange)).toEqual(['binary, so it cannot be shown as text']);
  });

  it('names both paths of a rename', () => {
    const files = read(
      gitPatch(
        write({ 'old name.txt': lines(20) }),
        (directory) => {
          renameSync(join(directory, 'old name.txt'), join(directory, 'new "name".txt'));
        },
        { renames: true },
      ),
    );
    expect(files).toHaveLength(1);
    expect(files[0]).toMatchObject({ kind: 'renamed', from: 'old name.txt', path: 'new "name".txt', hunks: '' });
  });

  it('reads paths with blanks, quotes, tabs, line breaks and letters of any language', () => {
    const names = ['with blank.txt', 'a b/c b/d.txt', 'quo"te.txt', 'back\\slash.txt', 'tab\t.txt', 'line\nbreak.txt', 'größe 日本.txt'];
    const added = read(gitPatch(nothing, write(Object.fromEntries(names.map((name) => [name, 'x\n'])))));
    expect(added.map((file) => file.path).sort()).toEqual([...names].sort());
    // Without a line of content, only the first line of a file names it.
    const empty = read(gitPatch(nothing, write(Object.fromEntries(names.map((name) => [name, ''])))));
    expect(empty.map((file) => file.path).sort()).toEqual([...names].sort());
  });

  it('is not misled by lines that look like headers', () => {
    const tricky = '-- a/other.txt\n++ b/other.txt\ndiff --git a/x b/x\n@@ -1 +1 @@\nGIT binary patch\n\\ No newline\n\n';
    const files = read(gitPatch(write({ 'a.txt': tricky }), write({ 'a.txt': 'x\n', 'b.txt': tricky })));
    expect(files.map(({ path, added, removed }) => [path, added, removed])).toEqual([
      ['a.txt', 1, 7],
      ['b.txt', 7, 0],
    ]);
  });

  it('refuses what it does not understand completely', () => {
    const patch = decode(gitPatch(write({ 'a.txt': lines(9) }), write({ 'a.txt': lines(9).replace('4', 'four') })));
    expect(readPatch(patch)).toHaveLength(1);
    for (const broken of [
      `warning: something\n${patch}`,
      patch.slice(0, patch.length - 20),
      patch.replace('@@ -', '@@ +'),
      patch.replace(' line 3', '?line 3'),
      patch.replace(' line 3\n', ''),
      `${patch}and more\n`,
      patch.replace('index ', 'unheard-of '),
      patch.replace('--- a/a.txt', '--- c/a.txt'),
    ]) {
      expect(broken).not.toBe(patch);
      expect(() => readPatch(broken)).toThrow(UnreadablePatch);
      expect(readChange({ bytes: new TextEncoder().encode(broken), digest: null, baseCommit: null }).files).toBeNull();
    }
    expect(readPatch('')).toEqual([]);
  });
});

function shown(patch: Uint8Array) {
  return render(<Changes files={read(patch)} />);
}

describe('showing a change', () => {
  it('shows the lines of a file with their signs, and is accessible', async () => {
    const { container } = shown(gitPatch(write({ 'a.txt': 'one\ntwo\n' }), write({ 'a.txt': 'one\n2\n' })));
    const file = screen.getByRole('region', { name: 'a.txt' });
    expect(within(file).getByText('two')).toHaveClass('diff-code-delete');
    expect(within(file).getByText('2', { selector: '.diff-code' })).toHaveClass('diff-code-insert');
    await expectAccessible(container);
  });

  it('says when a file has no line break at its end', () => {
    shown(gitPatch(write({ 'a.txt': 'one\n' }), write({ 'a.txt': 'one' })));
    expect(screen.getByText('The file has no line break at its end now.')).toBeVisible();
    expect(screen.queryByText(/before\./)).toBeNull();
  });

  it('marks bytes that are not UTF-8 and characters that cannot be seen', () => {
    const latin1 = new Uint8Array([0x67, 0x72, 0xfc, 0xdf, 0x0a]);
    shown(gitPatch(nothing, write({ 'latin1.txt': latin1, 'hidden.txt': 'if (admin\u202e\u2066) {\u200b}\n', 'dos.txt': 'a\r\n' })));
    expect(screen.getByText('gr\ufffd\ufffd')).toBeVisible();
    expect(screen.getByText('if (admin[U+202E][U+2066]) {[U+200B]}')).toBeVisible();
    // A different line ending is a difference that must be seen, but no warning.
    expect(screen.getByText('a␍')).toBeVisible();
    expect(screen.getAllByText(/characters that cannot be seen/)).toHaveLength(1);
  });

  it('marks what a path hides', () => {
    shown(gitPatch(nothing, write({ 'a\u202etxt.exe': 'x\n', 'b\nc': 'x\n' })));
    expect(screen.getByRole('region', { name: 'a[U+202E]txt.exe' })).toBeVisible();
    expect(screen.getByRole('region', { name: 'b[U+000A]c' })).toBeVisible();
  });

  it('closes a file of 501 lines at first, says how many it has, and opens it', async () => {
    shown(gitPatch(nothing, write({ 'at-limit.txt': lines(500, 'fits'), 'large.txt': lines(501, 'large') })));
    expect(screen.getByText('fits 499')).toBeVisible();
    expect(screen.queryByText('large 0')).toBeNull();
    expect(screen.getByText(/501 changed lines, not shown yet/)).toBeVisible();

    const toggle = screen.getByRole('button', { name: /large\.txt/ });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    await userEvent.setup().click(toggle);

    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByText('large 500')).toBeVisible();
  });

  it('lists all of 60 files and closes those beyond the first 50', () => {
    const files = Object.fromEntries(Array.from({ length: 60 }, (_, i) => [`f${String(i + 10)}.txt`, `content ${String(i)}\n`]));
    shown(gitPatch(nothing, write(files)));
    const list = within(screen.getByRole('list', { name: 'Files of the change' }));
    expect(list.getAllByRole('button', { name: /f\d\d\.txt/ })).toHaveLength(60);
    expect(list.getAllByRole('button', { expanded: true })).toHaveLength(50);
    expect(screen.getByText(/^60 files, 60 lines added/)).toBeVisible();
  });

  it('stays usable with a change of 20 MB', async () => {
    const row = 'x'.repeat(99);
    const patch = gitPatch(nothing, write({ 'huge.txt': `${row}\n`.repeat(200_000), 'small.txt': 'small\n' }));
    expect(patch.length).toBeGreaterThan(20_000_000);

    const start = performance.now();
    shown(patch);
    expect(performance.now() - start).toBeLessThan(3_000);
    expect(screen.getByText(/200000 changed lines, not shown yet/)).toBeVisible();
    expect(screen.getByText('small')).toBeVisible();

    await userEvent.setup().click(screen.getByRole('button', { name: /huge\.txt/ }));
    expect(screen.getByRole('button', { name: 'Show more of this file (198000 lines left)' })).toBeVisible();
  }, 30_000);

  it('says that an empty change is empty', () => {
    render(<Changes files={[]} />);
    expect(screen.getByText('The change is empty: no file differs.')).toBeVisible();
  });
});
