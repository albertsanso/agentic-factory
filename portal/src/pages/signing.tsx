import { useState } from 'react';
import { post } from '../api/client';
import ui from '../components/ui.module.css';

/**
 * Asks the factory to confirm a signature. The password goes to this call alone and is kept nowhere: the caller clears
 * its field as soon as it sends.
 */
export function useSignature() {
  const [pending, setPending] = useState(false);
  const [problem, setProblem] = useState<Error | null>(null);
  return {
    pending,
    problem,
    forget() {
      setProblem(null);
    },
    sign(subject: string, digest: string, password: string, then: (signature: string) => void) {
      setPending(true);
      setProblem(null);
      post<{ signature: string }>('/signatures', { password, subject, digest }).then(
        ({ signature }) => {
          setPending(false);
          then(signature);
        },
        (error: unknown) => {
          setPending(false);
          setProblem(error instanceof Error ? error : new Error(String(error)));
        },
      );
    },
  };
}

/** The password, with what is signed said before it is sent. */
export function PasswordToSign({
  id,
  signs,
  value,
  missing,
  onChange,
  field,
}: {
  id: string;
  /** Such as "I approve this change as code-owner". */
  signs: string;
  value: string;
  missing: boolean;
  onChange: (value: string) => void;
  field: React.Ref<HTMLInputElement>;
}) {
  return (
    <div className={ui.field}>
      <label htmlFor={id}>Your password</label>
      <input
        id={id}
        ref={field}
        type="password"
        autoComplete="current-password"
        value={value}
        aria-invalid={missing}
        aria-describedby={`${id}-missing ${id}-hint`}
        onChange={(event) => {
          onChange(event.target.value);
        }}
      />
      <span id={`${id}-missing`} className={ui.wrong} aria-live="polite">
        {missing && 'Enter your password to sign.'}
      </span>
      <span id={`${id}-hint`} className={ui.hint}>
        You sign: “{signs}”. Your name and the time are recorded with it.
      </span>
    </div>
  );
}
