import { useRef, useState } from 'react';
import { useSend } from '../api/queries';
import type { Gate } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import ui from '../components/ui.module.css';
import { PasswordToSign, useSignature } from './signing';

/** What a decision leads to, said before it is made. */
const WORDS = {
  change: {
    name: 'change',
    last: 'This is the last approval that is missing: after it the work goes on.',
    changes: 'Requested changes send the work back to the agents, and all approvals are needed again.',
  },
  specification: {
    name: 'specification',
    last: 'After your approval the agents write the code from this version.',
    changes: 'Requested changes lead to another version, which needs your approval again.',
  },
  action: {
    name: 'action',
    last: 'After your approval the factory starts this action on production, once.',
    changes: 'Nothing is started, and the incident is analysed again with your comment.',
  },
};

/**
 * The decision about a change or a specification. {@code shown} is the digest that came with what is shown on this page,
 * or null while nothing is.
 */
export function Decide({ gate, shown }: { gate: Gate; shown: string | null }) {
  const [role, setRole] = useState<string | null>(null);
  const [comment, setComment] = useState('');
  const [missing, setMissing] = useState(false);
  const field = useRef<HTMLTextAreaElement>(null);
  const [password, setPassword] = useState('');
  const [unsigned, setUnsigned] = useState(false);
  const passwordField = useRef<HTMLInputElement>(null);
  const signature = useSignature();
  const decision = useSend<
    { decision: string; role: string; change: string; comment?: string; signature?: string },
    Gate
  >(
    (input) => `/gates/${gate.id}/${input.decision}`,
    ({ role: as, change, comment: said, signature: signed }) => ({
      role: as,
      change,
      comment: said,
      signature: signed,
    }),
  );
  const words = WORDS[gate.subject === 'SPECIFICATION' ? 'specification' : gate.subject === 'ACTION' ? 'action' : 'change'];
  const roles = gate.decidable.roles;
  const chosen = role !== null && roles.includes(role) ? role : roles[0];

  if (chosen === undefined) {
    return (
      <Card title="Your decision">
        <p className={ui.notice}>{gate.decidable.reason ?? 'You cannot decide this'}.</p>
        <Problem error={decision.problem} doing="Your decision was not accepted." />
      </Card>
    );
  }
  if (shown === null) {
    return (
      <Card title="Your decision">
        <p className={ui.notice}>You can decide once the {words.name} is shown on this page.</p>
        <Problem error={decision.problem} />
      </Card>
    );
  }
  const others = gate.missingRoles.filter((missingRole) => missingRole !== chosen);
  return (
    <Card title="Your decision" waiting>
      <form
        className={ui.form}
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
        }}
      >
        {roles.length > 1 && (
          <div className={ui.field}>
            <label htmlFor="decide-as">Decide as</label>
            <select
              id="decide-as"
              aria-describedby="decide-as-hint"
              value={chosen}
              onChange={(event) => {
                setRole(event.target.value);
              }}
            >
              {roles.map((name) => (
                <option key={name}>{name}</option>
              ))}
            </select>
            <span id="decide-as-hint" className={ui.hint}>
              Each role needs another person, so you decide for one of them.
            </span>
          </div>
        )}
        <div className={ui.field}>
          <label htmlFor="comment">Comment</label>
          <textarea
            id="comment"
            ref={field}
            value={comment}
            aria-invalid={missing}
            aria-describedby="comment-missing comment-hint"
            onChange={(event) => {
              setComment(event.target.value);
            }}
          />
          <span id="comment-missing" className={ui.wrong} aria-live="polite">
            {missing && 'Say what should change: the agents work from your comment.'}
          </span>
          <span id="comment-hint" className={ui.hint}>
            Needed to request changes. An approval is sent without it.
          </span>
        </div>
        {gate.needsSignature && (
          <PasswordToSign
            id="password"
            signs={`I approve this ${words.name} as ${chosen}`}
            value={password}
            missing={unsigned}
            field={passwordField}
            onChange={(next) => {
              setPassword(next);
              setUnsigned(false);
            }}
          />
        )}
        <p id="effect" className={ui.muted}>
          {others.length === 0
            ? words.last
            : `${others.join(' and ')} must approve too: the work goes on only after that.`}{' '}
          {words.changes}
        </p>
        <div className={ui.actions}>
          <button
            type="button"
            className={ui.primary}
            aria-describedby="effect"
            disabled={decision.pending || signature.pending}
            onClick={() => {
              setMissing(false);
              decision.forget();
              if (!gate.needsSignature) {
                decision.send({ decision: 'approve', role: chosen, change: shown });
                return;
              }
              if (password === '') {
                setUnsigned(true);
                passwordField.current?.focus();
                return;
              }
              setPassword('');
              signature.sign(`gate:${gate.id}`, shown, password, (signed) => {
                decision.send({ decision: 'approve', role: chosen, change: shown, signature: signed });
              });
            }}
          >
            {gate.needsSignature ? `Sign and approve as ${chosen}` : `Approve as ${chosen}`}
          </button>
          <button
            type="button"
            className={ui.button}
            aria-describedby="effect"
            disabled={decision.pending}
            onClick={() => {
              if (comment.trim() === '') {
                setMissing(true);
                field.current?.focus();
                return;
              }
              setMissing(false);
              decision.send({ decision: 'request-changes', role: chosen, change: shown, comment }, () => {
                setComment('');
              });
            }}
          >
            Request changes as {chosen}
          </button>
        </div>
        <Problem error={signature.problem} doing="Nothing was signed or decided." />
        <Problem error={decision.problem} doing="Your decision was not accepted." />
      </form>
    </Card>
  );
}
