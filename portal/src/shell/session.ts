import { MutationCache, QueryCache, QueryClient, useQueryClient, useSuspenseQuery } from '@tanstack/react-query';
import { useCallback, useSyncExternalStore } from 'react';
import { ApiProblem, post, Unreachable } from '../api/client';
import { createQueryClient, queries } from '../api/queries';
import type { Session } from '../api/types';

/** Whether the session of this page has ended while the page was open. */
class Expiry {
  private expired = false;
  private readonly listeners = new Set<() => void>();

  readonly isExpired = () => this.expired;

  readonly subscribe = (listener: () => void) => {
    this.listeners.add(listener);
    return () => {
      this.listeners.delete(listener);
    };
  };

  set(expired: boolean) {
    this.expired = expired;
    this.listeners.forEach((listener) => {
      listener();
    });
  }
}

const expiries = new WeakMap<QueryClient, Expiry>();

/** A client that notices when a call is refused because nobody is signed in any more. */
export function createSessionClient(): QueryClient {
  const expiry = new Expiry();
  const base = createQueryClient();
  const client: QueryClient = new QueryClient({
    defaultOptions: base.getDefaultOptions(),
    queryCache: new QueryCache({
      onError: (error) => {
        notice(error);
      },
    }),
    mutationCache: new MutationCache({
      onError: (error) => {
        notice(error);
      },
    }),
  });
  // Without a session there was nobody to sign in again: the login screen takes over.
  const notice = (error: Error) => {
    if (isSignedOut(error) && client.getQueryData(queries.session.queryKey) !== undefined) {
      expiry.set(true);
    }
  };
  expiries.set(client, expiry);
  return client;
}

export function isSignedOut(error: unknown): boolean {
  return error instanceof ApiProblem && error.status === 401;
}

function useExpiry(): Expiry {
  const expiry = expiries.get(useQueryClient());
  if (expiry === undefined) {
    throw new Error('The query client was not made by createSessionClient');
  }
  return expiry;
}

export function useExpired(): boolean {
  const expiry = useExpiry();
  return useSyncExternalStore(expiry.subscribe, expiry.isExpired);
}

/** Starts a session. The password is sent once and kept nowhere. */
export function useSignIn(): (name: string, password: string) => Promise<void> {
  const client = useQueryClient();
  const expiry = useExpiry();
  return useCallback(
    async (name: string, password: string) => {
      const session = await post<Session>('/session', { name, password });
      client.setQueryData(queries.session.queryKey, session);
      expiry.set(false);
      await client.invalidateQueries({ predicate: (query) => query.queryKey[0] !== 'session' });
    },
    [client, expiry],
  );
}

/** Who is signed in. Only for pages inside the shell, which waits for it. */
export function useSession(): Session {
  return useSuspenseQuery(queries.session).data;
}

/** What the role allows. The server checks it again: this only keeps buttons away that would be refused. */
export function mayAct(session: Session): boolean {
  return session.role === 'requester' || session.role === 'operator';
}

/** Whether the role sets up projects. The server checks it again. */
export function setsUpProjects(session: Session): boolean {
  return session.role === 'operator';
}

/** Whether the role reads about agent versions, their prompts included. The server checks it again. */
export function readsAgents(session: Session): boolean {
  return session.role === 'operator' || session.role === 'auditor';
}

/** Whether the role reads workflow versions and drafts, which name every project. The server checks it again. */
export function readsWorkflows(session: Session): boolean {
  return session.role === 'operator' || session.role === 'auditor';
}

/** Whether the role reads the traces of runs, which hold what transcripts hold. The server checks it again. */
export function readsRuns(session: Session): boolean {
  return session.role === 'operator' || session.role === 'auditor';
}

/** Whether the role starts and stops replays, which cost money. The server checks it again. */
export function replaysRuns(session: Session): boolean {
  return session.role === 'operator';
}

/** Whether the role reads campaigns, which reach across projects. The server checks it again. */
export function readsCampaigns(session: Session): boolean {
  return session.role === 'operator' || session.role === 'auditor';
}

/** Whether the role creates and steers campaigns. The server checks it again. */
export function steersCampaigns(session: Session): boolean {
  return session.role === 'operator';
}

/** Whether the role decides about agent versions. The server checks it again. */
export function decidesAgents(session: Session): boolean {
  return session.role === 'operator';
}

/** Since when what is shown is out of date, or null: the oldest answer whose renewal failed. */
export function useOutOfDateSince(): number | null {
  const cache = useQueryClient().getQueryCache();
  return useSyncExternalStore(
    useCallback((listener) => cache.subscribe(listener), [cache]),
    () => {
      const failed = cache
        .getAll()
        .filter((query) => query.state.data !== undefined && isAway(query.state.error) && query.getObserversCount() > 0)
        .map((query) => query.state.dataUpdatedAt);
      return failed.length === 0 ? null : Math.min(...failed);
    },
  );
}

function isAway(error: unknown): boolean {
  return error instanceof Unreachable || (error instanceof ApiProblem && error.status >= 500);
}
