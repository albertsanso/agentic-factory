import { useId, useMemo, useState } from 'react';
import { Diff, Hunk, type HunkData, parseDiff } from 'react-diff-view';
import 'react-diff-view/style/index.css';
import { changePath } from '../api/client';
import type { Change } from '../api/types';
import { hasInvisible, reveal } from '../components/text';
import { plural } from '../components/values';
import ui from '../components/ui.module.css';
import styles from './Changes.module.css';
import { decode, type FileChange, readPatch } from './patch';

/** Files with more changed lines are closed at first, and so are all beyond the first ones. */
export const OPEN_LINES = 500;
export const OPEN_FILES = 50;
/** What one step of an opened file shows, so that a very large one does not stop the browser. */
export const STEP_LINES = 2_000;

export type ReadChange = { files: FileChange[]; problem: null } | { files: null; problem: string };

export function readChange(change: Change): ReadChange {
  try {
    return { files: readPatch(decode(change.bytes)), problem: null };
  } catch (e) {
    return { files: null, problem: e instanceof Error ? e.message : String(e) };
  }
}

export function DownloadChange({ workItemId }: { workItemId: string }) {
  return (
    <a href={changePath(workItemId)} download={`${workItemId}.patch`}>
      Download the change
    </a>
  );
}

/** A path on one line, whatever its name holds. */
export function onePath(path: string): string {
  return reveal(path).replaceAll('\n', '[U+000A]').replaceAll('\t', '[U+0009]');
}

/** Every file of the change. Which of them are open stays as it is while the page around it updates. */
export function Changes({ files }: { files: FileChange[] }) {
  const [toggled, setToggled] = useState<ReadonlySet<number>>(new Set());
  const added = files.reduce((sum, file) => sum + file.added, 0);
  const removed = files.reduce((sum, file) => sum + file.removed, 0);
  if (files.length === 0) {
    return <p>The change is empty: no file differs.</p>;
  }
  return (
    <div className={ui.stack}>
      <p className={ui.muted}>
        {plural(files.length, 'file')}, {plural(added, 'line')} added, {plural(removed, 'line')} removed.
      </p>
      <ul className={styles.files} aria-label="Files of the change">
        {files.map((file, index) => {
          const open = isOpenAtFirst(file, index) !== toggled.has(index);
          return (
            <li key={index}>
              <File
                file={file}
                open={open}
                onToggle={() => {
                  setToggled((before) => {
                    const after = new Set(before);
                    if (!after.delete(index)) {
                      after.add(index);
                    }
                    return after;
                  });
                }}
              />
            </li>
          );
        })}
      </ul>
    </div>
  );
}

function isOpenAtFirst(file: FileChange, index: number): boolean {
  return index < OPEN_FILES && file.added + file.removed <= OPEN_LINES;
}

/** What Git says about a file besides its lines. */
export function facts(file: FileChange): string[] {
  const said: string[] = [];
  if (file.kind === 'renamed' || file.kind === 'copied') {
    said.push(`${file.kind} from ${onePath(file.from ?? '')}`);
  } else if (file.kind !== 'modified') {
    said.push(file.kind);
  }
  if (file.binary) {
    said.push('binary, so it cannot be shown as text');
  }
  if (file.kind === 'added' && file.newMode === '100755') {
    said.push('executable');
  }
  if (file.newMode === '120000' || file.oldMode === '120000') {
    said.push('a symbolic link');
  }
  if (file.newMode === '160000' || file.oldMode === '160000') {
    said.push('a submodule');
  }
  if (file.oldMode !== null && file.newMode !== null) {
    said.push(`mode changed from ${file.oldMode} to ${file.newMode}`);
  }
  return said;
}

function File({ file, open, onToggle }: { file: FileChange; open: boolean; onToggle: () => void }) {
  const content = useId();
  const path = onePath(file.path);
  const said = facts(file);
  const lines = file.added + file.removed;
  return (
    <section className={styles.file} aria-label={path}>
      <div className={styles.head}>
        {file.hunks === '' ? (
          <span className={styles.path}>{path}</span>
        ) : (
          <button type="button" aria-expanded={open} aria-controls={content} className={styles.toggle} onClick={onToggle}>
            <span aria-hidden="true">{open ? '▾' : '▸'}</span> <span className={styles.path}>{path}</span>
          </button>
        )}
        <span className={ui.muted}>
          {said.join(', ')}
          {said.length > 0 && ' · '}
          {file.hunks === '' && !file.binary ? 'no line changed' : null}
          {file.hunks !== '' && (
            <>
              <span className={styles.added}>+{file.added}</span> <span className={styles.removed}>−{file.removed}</span>
              {!open && ` · ${plural(lines, 'changed line')}, not shown yet`}
            </>
          )}
        </span>
      </div>
      <div id={content}>{open && file.hunks !== '' && <Lines file={file} path={path} />}</div>
    </section>
  );
}

function Lines({ file, path }: { file: FileChange; path: string }) {
  const [steps, setSteps] = useState(1);
  const parsed = useMemo(() => hunksOf(file), [file]);
  const { hunks, left } = useMemo(() => upTo(parsed.hunks, steps * STEP_LINES), [parsed, steps]);
  return (
    <>
      {parsed.marked && (
        <p className={styles.warning}>
          This file holds characters that cannot be seen or that change how text is read. They are shown as marks such as
          [U+202E].
        </p>
      )}
      {/* The only part of the portal that scrolls sideways, so a keyboard must reach it. */}
      {/* eslint-disable-next-line jsx-a11y/no-noninteractive-tabindex */}
      <div className={styles.scroll} role="region" aria-label={`Lines of ${path}`} tabIndex={0}>
        <Diff viewType="unified" diffType="modify" hunks={hunks} className={styles.diff ?? ''}>
          {(shown) => shown.map((hunk) => <Hunk key={hunk.content} hunk={hunk} />)}
        </Diff>
      </div>
      {parsed.noNewline.map((what) => (
        <p key={what} className={ui.muted}>
          {what}
        </p>
      ))}
      {left > 0 && (
        <button
          type="button"
          className={ui.button}
          onClick={() => {
            setSteps(steps + 1);
          }}
        >
          Show more of this file ({plural(left, 'line')} left)
        </button>
      )}
    </>
  );
}

/** The names are read by {@link readPatch}; the parser of the library gets only the hunks. */
function hunksOf(file: FileChange): { hunks: HunkData[]; marked: boolean; noNewline: string[] } {
  const marked = hasInvisible(file.hunks.replaceAll('\r\n', '\n'));
  const text = `diff --git a/f b/f\n--- a/f\n+++ b/f\n${reveal(file.hunks).replace(/\n$/, '')}`;
  const parsed = parseDiff(text)[0];
  const noNewline = [];
  if (file.kind !== 'added' && parsed?.oldEndingNewLine === false) {
    noNewline.push('The file had no line break at its end before.');
  }
  if (file.kind !== 'deleted' && parsed?.newEndingNewLine === false) {
    noNewline.push('The file has no line break at its end now.');
  }
  return { hunks: parsed?.hunks ?? [], marked, noNewline };
}

function upTo(hunks: HunkData[], lines: number): { hunks: HunkData[]; left: number } {
  const shown: HunkData[] = [];
  let room = lines;
  let left = 0;
  for (const hunk of hunks) {
    const changes = hunk.changes.slice(0, Math.max(0, room));
    room -= hunk.changes.length;
    left += hunk.changes.length - changes.length;
    if (changes.length > 0) {
      shown.push(changes.length === hunk.changes.length ? hunk : { ...hunk, changes });
    }
  }
  return { hunks: shown, left };
}
