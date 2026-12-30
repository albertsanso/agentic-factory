import { useId, useRef, useState } from 'react';
import { releasesOf, useSend } from '../api/queries';
import type { Release } from '../api/types';
import { Problem } from '../components/Problem';
import ui from '../components/ui.module.css';
import { PasswordToSign, useSignature } from './signing';

/**
 * The sign-off of a release for one approver role. A decision is only sent for the digest that was shown when the reader
 * could first decide: with another one, they first have to say that they looked again.
 */
export function DecideRelease({
  project,
  number,
  version,
  digest,
  decidable,
  missing,
  needsSignature,
}: {
  project: string;
  number: number;
  version: string;
  digest: string;
  decidable: string[];
  missing: string[];
  needsSignature: boolean;
}) {
  const id = useId();
  const [seen, setSeen] = useState<string | null>(decidable.length > 0 ? digest : null);
  const [role, setRole] = useState<string | null>(null);
  const [comment, setComment] = useState('');
  const [silent, setSilent] = useState(false);
  const field = useRef<HTMLTextAreaElement>(null);
  const [password, setPassword] = useState('');
  const [unsigned, setUnsigned] = useState(false);
  const passwordField = useRef<HTMLInputElement>(null);
  const signature = useSignature();
  const decision = useSend<
    { decision: string; role: string; digest: string; comment?: string; signature?: string },
    Release
  >(
    (input) => `${releasesOf(project)}/${String(number)}/${input.decision}`,
    ({ role: as, digest: shown, comment: said, signature: signed }) => ({
      role: as,
      digest: shown,
      comment: said,
      signature: signed,
    }),
  );
  const chosen = role !== null && decidable.includes(role) ? role : decidable[0];
  if (seen === null && chosen !== undefined) {
    setSeen(digest);
  }
  if (chosen === undefined || seen === null) {
    return <Problem error={decision.problem} doing="Your decision was not accepted." />;
  }
  if (digest !== seen) {
    return (
      <div className={ui.stack}>
        <Problem error={decision.problem} doing="Your decision was not accepted." />
        <div role="alert" className={ui.notice}>
          <strong>The release changed while you were reading it.</strong> This page shows it as it is now.
        </div>
        <div className={ui.actions}>
          <button
            type="button"
            className={ui.button}
            onClick={() => {
              decision.forget();
              setSeen(digest);
            }}
          >
            I have looked at the new content
          </button>
        </div>
      </div>
    );
  }
  const others = missing.filter((name) => name !== chosen);
  return (
    <form
      className={ui.form}
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
      }}
    >
      {decidable.length > 1 && (
        <div className={ui.field}>
          <label htmlFor={`${id}-role`}>Decide as</label>
          <select
            id={`${id}-role`}
            value={chosen}
            onChange={(event) => {
              setRole(event.target.value);
            }}
          >
            {decidable.map((name) => (
              <option key={name}>{name}</option>
            ))}
          </select>
        </div>
      )}
      <div className={ui.field}>
        <label htmlFor={`${id}-comment`}>Comment</label>
        <textarea
          id={`${id}-comment`}
          ref={field}
          value={comment}
          aria-invalid={silent}
          aria-describedby={`${id}-silent ${id}-hint`}
          onChange={(event) => {
            setComment(event.target.value);
          }}
        />
        <span id={`${id}-silent`} className={ui.wrong} aria-live="polite">
          {silent && 'Say what should be different.'}
        </span>
        <span id={`${id}-hint`} className={ui.hint}>
          Needed to refuse. An approval is sent without it.
        </span>
      </div>
      {needsSignature && (
        <PasswordToSign
          id={`${id}-password`}
          signs={`I approve this release as ${chosen}`}
          value={password}
          missing={unsigned}
          field={passwordField}
          onChange={(next) => {
            setPassword(next);
            setUnsigned(false);
          }}
        />
      )}
      <p id={`${id}-effect`} className={ui.muted}>
        {others.length > 0
          ? `${others.join(' and ')} must approve too, each role another person.`
          : 'This is the last approval that is missing: with it the release is signed.'}
      </p>
      <Problem error={signature.problem} doing="Nothing was signed or decided." />
      <Problem error={decision.problem} doing="Your decision was not accepted." />
      <div className={ui.actions}>
        <button
          type="button"
          className={ui.primary}
          aria-describedby={`${id}-effect`}
          disabled={decision.pending || signature.pending}
          onClick={() => {
            setSilent(false);
            decision.forget();
            if (!needsSignature) {
              decision.send({ decision: 'approve', role: chosen, digest: seen });
              return;
            }
            if (password === '') {
              setUnsigned(true);
              passwordField.current?.focus();
              return;
            }
            setPassword('');
            signature.sign(`release:${project}/${String(number)}`, seen, password, (signed) => {
              decision.send({ decision: 'approve', role: chosen, digest: seen, signature: signed });
            });
          }}
        >
          {needsSignature ? `Sign and approve ${version} as ${chosen}` : `Approve ${version} as ${chosen}`}
        </button>
        <button
          type="button"
          className={ui.button}
          disabled={decision.pending}
          onClick={() => {
            if (comment.trim() === '') {
              setSilent(true);
              field.current?.focus();
              return;
            }
            setSilent(false);
            decision.send({ decision: 'refuse', role: chosen, digest: seen, comment });
          }}
        >
          Refuse as {chosen}
        </button>
      </div>
    </form>
  );
}
