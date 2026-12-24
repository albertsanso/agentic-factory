import { useId, useRef, useState } from 'react';
import { ApiProblem } from '../api/client';
import ui from '../components/ui.module.css';
import { isSignedOut, useSignIn } from './session';

/** The fields are not controlled: the password is read once, when it is sent, and then removed. */
export function SignInForm({ onSignedIn }: { onSignedIn?: () => void }) {
  const signIn = useSignIn();
  const nameField = useRef<HTMLInputElement>(null);
  const passwordField = useRef<HTMLInputElement>(null);
  const [sending, setSending] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);
  const describedBy = useId();

  async function submit() {
    const name = nameField.current;
    const password = passwordField.current;
    if (name === null || password === null || sending) {
      return;
    }
    const missing = [name, password].find((field) => field.value.trim() === '');
    if (missing !== undefined) {
      setProblem(missing === name ? 'Enter your user name.' : 'Enter your password.');
      missing.focus();
      return;
    }
    setSending(true);
    setProblem(null);
    try {
      await signIn(name.value.trim(), password.value);
      password.value = '';
      onSignedIn?.();
    } catch (e) {
      setProblem(wrong(e));
      password.focus();
      password.select();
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
        User name
        <input
          ref={nameField}
          type="text"
          name="username"
          autoComplete="username"
          autoCapitalize="off"
          spellCheck={false}
          aria-invalid={problem !== null}
          aria-describedby={describedBy}
        />
      </label>
      <label className={ui.field}>
        Password
        <input
          ref={passwordField}
          type="password"
          name="password"
          autoComplete="current-password"
          aria-invalid={problem !== null}
          aria-describedby={describedBy}
        />
      </label>
      <div id={describedBy} aria-live="polite">
        {problem === null ? (
          <span className={ui.hint}>Whoever runs the factory gives you both.</span>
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

function wrong(e: unknown): string {
  if (isSignedOut(e)) {
    return 'The user name or the password is wrong.';
  }
  if (e instanceof ApiProblem && e.status === 429) {
    return 'Too many attempts. Wait half a minute, and try again.';
  }
  return e instanceof ApiProblem && e.status === 404
    ? 'This factory does not let anybody sign in here.'
    : 'The factory cannot be reached. Try again later.';
}
