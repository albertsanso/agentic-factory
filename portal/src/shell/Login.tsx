import { useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { Navigate, useNavigate, useSearchParams } from 'react-router';
import { queries } from '../api/queries';
import ui from '../components/ui.module.css';
import { Logo } from './Logo';
import { SignInForm } from './SignInForm';
import styles from './Shell.module.css';

/** Only a page of the portal: an address that starts with two slashes, or anything else, would lead elsewhere. */
export function pageToOpen(to: string | null): string {
  if (to === null || !/^\/(?![/\\])/.test(to) || to.includes('\\') || to.startsWith('/login')) {
    return '/work-items';
  }
  return to;
}

export function Login() {
  const [parameters] = useSearchParams();
  const navigate = useNavigate();
  const signedIn = useQueryClient().getQueryData(queries.session.queryKey) !== undefined;
  const to = pageToOpen(parameters.get('to'));
  useEffect(() => {
    document.title = 'Sign in · Agentic Factory';
  }, []);
  if (signedIn) {
    return <Navigate to={to} replace />;
  }
  return (
    <main className={styles.login}>
      <div className={ui.card}>
        <Logo />
        <h1 className={styles.loginTitle}>Sign in</h1>
        <SignInForm
          onSignedIn={() => {
            void navigate(to, { replace: true });
          }}
        />
      </div>
    </main>
  );
}
