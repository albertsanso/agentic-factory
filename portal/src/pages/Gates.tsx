import { Link } from 'react-router';
import type { Gate, RiskReason } from '../api/types';
import { Chip, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted, Words } from '../components/Untrusted';
import { Moment, plural } from '../components/values';
import { onePath } from '../diff/Changes';

export function Decisions({ gate }: { gate: Gate }) {
  return gate.decisions.length === 0 ? (
    <p className={ui.muted}>Nobody has decided yet.</p>
  ) : (
    <ul className={ui.list}>
      {gate.decisions.map((decision) => (
        <li key={`${decision.role} ${decision.approver}`}>
          <div className={ui.row}>
            <span>
              <strong>{decision.approver}</strong> as {decision.role}
            </span>
            <Status kind="gate" value={decision.decision} />
          </div>
          <div className={ui.muted}>
            <Moment at={decision.decidedAt} />
          </div>
          {decision.meaning !== null && <p className={ui.muted}>Signed: “{decision.meaning}”</p>}
          {decision.comment !== null && <Words text={decision.comment} />}
        </li>
      ))}
    </ul>
  );
}

export function Gates({ gates }: { gates: Gate[] }) {
  if (gates.length === 0) {
    return <p className={ui.muted}>No approval was asked for so far.</p>;
  }
  return (
    <ul className={ui.list}>
      {gates.map((gate) => (
        <li key={gate.id} className={ui.stack}>
          <div className={ui.row}>
            <Link to={`/approvals/${gate.id}`}>After {gate.stage}</Link>
            <Status kind="gate" value={gate.status} />
          </div>
          <div className={ui.muted}>
            {gate.subject === 'SPECIFICATION' ? 'Specification' : `Tier ${String(gate.tier)}`} · opened <Moment at={gate.openedAt} />
            {gate.status === 'OPEN' && ` · still needs ${gate.missingRoles.join(' and ')}`}
          </div>
          <Decisions gate={gate} />
        </li>
      ))}
    </ul>
  );
}

const SHOWN_FILES = 100;

export function RiskReasons({ reasons }: { reasons: RiskReason[] }) {
  if (reasons.length === 0) {
    return <p className={ui.muted}>No rule names a reason.</p>;
  }
  return (
    <ul className={ui.list}>
      {reasons.map((reason, index) => (
        <li key={index}>
          <div className={ui.chips}>
            <Chip>Tier {reason.tier}</Chip>
            <span>{reason.rule === 'agent' ? 'An agent raised the tier' : `Rule “${reason.rule}”`}</span>
          </div>
          {reason.detail !== null && (
            <div>
              <Untrusted text={reason.detail} />
            </div>
          )}
          {reason.files.length > 0 && (
            <details>
              <summary>{plural(reason.files.length, 'file')}</summary>
              <ul className={ui.code}>
                {reason.files.slice(0, SHOWN_FILES).map((file) => (
                  <li key={file}>{onePath(file)}</li>
                ))}
              </ul>
              {reason.files.length > SHOWN_FILES && (
                <p className={ui.muted}>And {reason.files.length - SHOWN_FILES} more.</p>
              )}
            </details>
          )}
        </li>
      ))}
    </ul>
  );
}
