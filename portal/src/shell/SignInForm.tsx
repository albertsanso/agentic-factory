import { useId, useRef, useState } from 'react';
import { ApiProblem } from '../api/client';
import ui from '../components/ui.module.css';
import { isSignedOut, useSignIn } from './session';

/** The field is not controlled: the token is read from it once, when it is sent, and then removed. */
export function SignInForm({ onSignedIn }: { onSignedIn?: () => void }) {
  const signIn = useSignIn();
  const field = useRef<HTMLInputElement>(null);
  const [sending, setSending] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const describedBy = useId();

  async function submit() {
    const input = field.current;
    if (input === null || sending) {
      return;
    }
    if (input.value.trim() === '') {
      setProblem('Enter your API token.');
      input.focus();
      return;
    }
    setSending(true);
    setProblem(null);
    try {
      await signIn(input.value.trim());
      input.value = '';
      onSignedIn?.();
    } catch (e) {
      setProblem(
        isSignedOut(e)
          ? 'This token is not valid.'
          : e instanceof ApiProblem && e.status === 404
            ? 'This factory does not let anybody sign in here.'
            : 'The factory cannot be reached. Try again later.',
      );
      input.focus();
    } finally {
      setSending(false);
    }
  }

  return (
    <form
      className={ui.form}
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        void submit();
      }}
    >
      <label className={ui.field}>
        API token
        <input
          ref={field}
          type="password"
          name="token"
          autoComplete="current-password"
          autoCapitalize="off"
          spellCheck={false}
          aria-invalid={problem !== null}
          aria-describedby={describedBy}
        />
      </label>
      <div id={describedBy} aria-live="polite">
        {problem === null ? (
          <span className={ui.hint}>Whoever runs the factory gives you one.</span>
        ) : (
          <span className={ui.wrong}>{problem}</span>
        )}
      </div>
      <button type="submit" className={ui.primary} disabled={sending}>
        {sending ? 'Signing in…' : 'Sign in'}
      </button>
    </form>
  );
}
