import { useQuery, useQueryClient } from '@tanstack/react-query';
import { Suspense, useState } from 'react';
import { NavLink, Navigate, Outlet, useLocation, useNavigate } from 'react-router';
import { remove } from '../api/client';
import { queries } from '../api/queries';
import type { Session } from '../api/types';
import { Dialog } from '../components/Dialog';
import { Problem } from '../components/Problem';
import { clock, plural } from '../components/values';
import ui from '../components/ui.module.css';
import { AutomaticMerging } from './AutomaticMerging';
import { Logo } from './Logo';
import { isSignedOut, readsAgents, readsCampaigns, readsRuns, readsWorkflows, useExpired, useOutOfDateSince } from './session';
import styles from './Shell.module.css';
import { SignInForm } from './SignInForm';

/** Around every page: who is signed in, the way to the others, and whether what is shown is current. */
export function Shell() {
  const session = useQuery(queries.session);
  const location = useLocation();
  const expired = useExpired();
  if (session.data === undefined) {
    if (isSignedOut(session.error)) {
      const to = encodeURIComponent(location.pathname + location.search);
      return <Navigate to={`/login?to=${to}`} replace />;
    }
    return (
      <main className={styles.login}>
        {session.error === null ? (
          <p role="status">Loading…</p>
        ) : (
          <div className={ui.stack}>
            <Problem error={session.error} />
            <button type="button" className={ui.button} onClick={() => void session.refetch()}>
              Try again
            </button>
          </div>
        )}
      </main>
    );
  }
  return (
    <div className={styles.shell}>
      <a href="#content" className={styles.skip}>
        Skip to the content
      </a>
      <aside className={styles.side}>
        <Logo />
        <Navigation session={session.data} />
        <Account name={session.data.name} role={session.data.role} />
      </aside>
      <main id="content" className={styles.content} tabIndex={-1}>
        <OutOfDate />
        <Suspense fallback={null}>
          <AutomaticMerging />
        </Suspense>
        <Suspense fallback={<p role="status">Loading…</p>}>
          <Outlet />
        </Suspense>
      </main>
      {expired && (
        <Dialog title="Sign in again">
          <p className={ui.muted}>Your session has ended. What you wrote on this page is still there.</p>
          <SignInForm />
        </Dialog>
      )}
    </div>
  );
}

function Navigation({ session }: { session: Session }) {
  const gates = useQuery(queries.openGates);
  const scopes = useQuery(queries.scopeApprovals);
  const releases = useQuery(queries.releaseApprovals);
  const waiting =
    (gates.data?.length ?? 0) + (scopes.data?.length ?? 0) + (releases.data?.approvals.length ?? 0);
  return (
    <nav aria-label="Main" className={styles.nav}>
      <NavLink to="/" end>
        Dashboard
      </NavLink>
      <NavLink to="/work-items">Work items</NavLink>
      <NavLink to="/approvals">
        Approvals
        {waiting > 0 && (
          <span className={styles.badge}>
            <span aria-hidden="true">{waiting}</span>
            <span className="visually-hidden">, {plural(waiting, 'waits', 'wait')} for you</span>
          </span>
        )}
      </NavLink>
      <NavLink to="/incidents">Incidents</NavLink>
      <NavLink to="/projects">Projects</NavLink>
      {readsCampaigns(session) && <NavLink to="/campaigns">Campaigns</NavLink>}
      {readsAgents(session) && <NavLink to="/agents">Agents</NavLink>}
      {readsWorkflows(session) && <NavLink to="/workflows">Workflows</NavLink>}
      {readsRuns(session) && <NavLink to="/runs">Agent runs</NavLink>}
      <NavLink to="/new">New intent</NavLink>
    </nav>
  );
}

function Account({ name, role }: { name: string; role: string }) {
  const client = useQueryClient();
  const navigate = useNavigate();
  const [problem, setProblem] = useState<Error | null>(null);
  async function signOut() {
    try {
      await remove('/session');
    } catch (e) {
      setProblem(e as Error);
      return;
    }
    // Nothing of what was shown stays in the page, and without the session the login screen does not lead back.
    client.clear();
    await navigate('/login', { replace: true });
  }
  return (
    <div className={styles.account}>
      <div>
        <div className={styles.name}>{name}</div>
        <div className={styles.sub}>{role}</div>
      </div>
      <button type="button" className={ui.button} onClick={() => void signOut()}>
        Sign out
      </button>
      <Problem error={problem} doing="You are still signed in." />
    </div>
  );
}

function OutOfDate() {
  const since = useOutOfDateSince();
  return (
    <div role="status">
      {since !== null && (
        <p className={styles.stale}>
          <strong>Out of date since {clock(since)}.</strong> The factory does not answer. This page keeps trying.
        </p>
      )}
    </div>
  );
}
