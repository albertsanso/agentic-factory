import { onePath } from '../diff/Changes';
import { Status } from './Status';
import ui from './ui.module.css';
import { Untrusted } from './Untrusted';

export interface FindingView {
  severity: string;
  about: string;
  path: string | null;
  line: number;
  problem: string;
  consequence: string | null;
  /** Something else to say, such as who accepted it. */
  more?: React.ReactNode;
}

export function Findings({ findings }: { findings: FindingView[] }) {
  return (
    <ul className={ui.list}>
      {findings.map((finding, index) => (
        <li key={index}>
          <div className={ui.chips}>
            <Status kind="severity" value={finding.severity} />
            <span className={ui.muted}>
              <Untrusted text={finding.about} />
            </span>
            {finding.path !== null && finding.path !== '' && (
              <span className={ui.code}>
                {onePath(finding.path)}
                {finding.line > 0 && `:${String(finding.line)}`}
              </span>
            )}
          </div>
          <div>
            <Untrusted text={finding.problem} />
          </div>
          {finding.consequence !== null && finding.consequence !== '' && (
            <div className={ui.muted}>
              <Untrusted text={finding.consequence} />
            </div>
          )}
          {finding.more}
        </li>
      ))}
    </ul>
  );
}
