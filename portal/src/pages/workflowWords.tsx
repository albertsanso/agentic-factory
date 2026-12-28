import type { SettingChange } from '../api/types';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { readsWorkflows, useSession } from '../shell/session';
import { PageHeader } from '../shell/Page';
import projects from './Projects.module.css';

export function ForReadersOfWorkflows({ children }: { children: React.ReactNode }) {
  const session = useSession();
  return readsWorkflows(session) ? (
    children
  ) : (
    <>
      <PageHeader title="Workflows" />
      <p className={ui.notice}>Operators and auditors see workflows, and you are signed in as {session.role}.</p>
    </>
  );
}

export const tiers = (tier: number) => `from tier ${String(tier)}`;

export function workflowAt(version: string): string {
  const [name = '', number = ''] = version.split('@');
  return `/workflows/${encodeURIComponent(name)}/${encodeURIComponent(number)}`;
}

/** What differs from the base, one line for each setting. */
export function Changes({ changes }: { changes: SettingChange[] }) {
  if (changes.length === 0) {
    return <p className={ui.muted}>Nothing differs.</p>;
  }
  return (
    <table className={projects.differences}>
      <thead>
        <tr>
          <th scope="col">Setting</th>
          <th scope="col">Before</th>
          <th scope="col">After</th>
        </tr>
      </thead>
      <tbody>
        {changes.map((change) => (
          <tr key={change.setting}>
            <th scope="row">
              <Untrusted text={change.setting} />
            </th>
            <td>{change.from === null ? 'none' : <Untrusted text={change.from} />}</td>
            <td>{change.to === null ? 'none' : <Untrusted text={change.to} />}</td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

export function Lines({ lines }: { lines: string[] }) {
  return (
    <ul className={projects.problems}>
      {lines.map((line) => (
        <li key={line}>
          <Untrusted text={line} />
        </li>
      ))}
    </ul>
  );
}
