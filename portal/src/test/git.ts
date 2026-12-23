import { execFileSync } from 'node:child_process';
import { chmodSync, mkdtempSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

/** The patch that Git writes for a change, as the factory collects it, or with renames. */
export function gitPatch(
  before: (directory: string) => void,
  after: (directory: string) => void,
  { renames = false } = {},
): Uint8Array {
  const directory = mkdtempSync(join(tmpdir(), 'asf-portal-'));
  const git = (...options: string[]) =>
    execFileSync('git', ['-c', 'core.autocrlf=false', '-c', 'user.name=t', '-c', 'user.email=t@t', ...options], {
      cwd: directory,
      maxBuffer: 100 * 1024 * 1024,
      env: { PATH: process.env.PATH, HOME: directory, GIT_CONFIG_NOSYSTEM: '1' },
    });
  try {
    git('init', '--quiet');
    before(directory);
    git('add', '--all');
    git('commit', '--quiet', '--allow-empty', '-m', 'before');
    after(directory);
    git('add', '--all');
    const patch = git(
      'diff', '--cached', '--binary', '--no-color', '--no-ext-diff', '--no-textconv',
      renames ? '--find-renames' : '--no-renames',
    );
    return new Uint8Array(patch);
  } finally {
    rmSync(directory, { recursive: true, force: true });
  }
}

export function makeExecutable(file: string) {
  chmodSync(file, 0o755);
}
