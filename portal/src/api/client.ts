import type { Change, SetupProblem, SimilarWork } from './types';

/** An answer of the API that is not the one asked for. {@code message} is what the API says, for people to read. */
export class ApiProblem extends Error {
  readonly status: number;
  /** What is wrong with a project, each with its step. Empty for every other refusal. */
  readonly problems: SetupProblem[];
  /** The criterion, work item or field that it is about, or null. */
  readonly subject: string | null;

  constructor(status: number, detail: string, problems: SetupProblem[] = [], subject: string | null = null) {
    super(detail);
    this.name = 'ApiProblem';
    this.status = status;
    this.problems = problems;
    this.subject = subject;
  }
}

/** The factory gave no answer at all, or one that did not come from it. */
export class Unreachable extends Error {
  constructor() {
    super('The factory cannot be reached.');
    this.name = 'Unreachable';
  }
}

const TIMEOUT_MILLIS = 30_000;

/** The header tells the control plane that the portal itself sent the call: no other site can send it. */
const HEADERS = { 'X-Asf-Portal': '1' };

async function send(method: string, path: string, body?: unknown): Promise<Response> {
  let response: Response;
  try {
    response = await fetch(path, {
      method,
      credentials: 'same-origin',
      cache: 'no-store',
      redirect: 'error',
      signal: AbortSignal.timeout(TIMEOUT_MILLIS),
      headers: body === undefined ? HEADERS : { ...HEADERS, 'Content-Type': 'application/json' },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    });
  } catch {
    throw new Unreachable();
  }
  // What a proxy answers while the control plane is away.
  if (response.status === 502 || response.status === 504) {
    throw new Unreachable();
  }
  if (!response.ok) {
    const { detail, problems, subject } = await refusal(response);
    throw new ApiProblem(response.status, detail, problems, subject);
  }
  return response;
}

async function refusal(
  response: Response,
): Promise<{ detail: string; problems: SetupProblem[]; subject: string | null }> {
  try {
    const problem: unknown = await response.json();
    if (typeof problem === 'object' && problem !== null && 'detail' in problem && typeof problem.detail === 'string') {
      const problems = 'problems' in problem && Array.isArray(problem.problems) ? problem.problems : [];
      const subject = 'subject' in problem && typeof problem.subject === 'string' ? problem.subject : null;
      return { detail: problem.detail, problems: problems as SetupProblem[], subject };
    }
  } catch {
    // Not every refusal has a body.
  }
  return { detail: `The factory refused this (${String(response.status)}).`, problems: [], subject: null };
}

export async function get<T>(path: string): Promise<T> {
  return (await (await send('GET', path)).json()) as T;
}

/** As {@link get}, with null for what does not exist yet, such as an assessment. */
export async function getIfAny<T>(path: string): Promise<T | null> {
  try {
    return await get<T>(path);
  } catch (e) {
    if (e instanceof ApiProblem && e.status === 404) {
      return null;
    }
    throw e;
  }
}

export async function post<T>(path: string, body?: unknown): Promise<T> {
  return sendAndRead('POST', path, body);
}

const SIMILAR_TIMEOUT_MILLIS = 3_000;

/**
 * The open work that seems to ask for the same as an intent. It changes nothing, so it does not go through useSend,
 * and it is only a help: none if the factory does not say so in time.
 */
export async function similarWork(intent: { repository: string; text: string }): Promise<SimilarWork[]> {
  let timer: number | undefined;
  const late = new Promise<SimilarWork[]>((resolve) => {
    timer = window.setTimeout(() => {
      resolve([]);
    }, SIMILAR_TIMEOUT_MILLIS);
  });
  try {
    return await Promise.race([post<SimilarWork[]>('/intents/similar', intent), late]);
  } catch {
    return [];
  } finally {
    window.clearTimeout(timer);
  }
}

/** With {@code undefined} for an answer without content. */
export async function sendAndRead<T>(
  method: 'POST' | 'PUT' | 'PATCH' | 'DELETE',
  path: string,
  body?: unknown,
): Promise<T> {
  const response = await send(method, path, body);
  return (response.status === 204 ? undefined : await response.json()) as T;
}

/** Replaces what is there. The answer is not read, as not every one has a body. */
export async function put(path: string, body: unknown): Promise<void> {
  await send('PUT', path, body);
}

export async function remove(path: string): Promise<void> {
  await send('DELETE', path);
}

export async function getChange(workItemId: string): Promise<Change> {
  const response = await send('GET', changePath(workItemId));
  let bytes: Uint8Array;
  try {
    bytes = new Uint8Array(await response.arrayBuffer());
  } catch {
    throw new Unreachable();
  }
  return {
    bytes,
    digest: response.headers.get('X-Change-Digest'),
    baseCommit: response.headers.get('X-Base-Commit'),
  };
}

/** A download that the page saves itself, so that a refusal is shown in its words. */
export async function getFile(path: string): Promise<Blob> {
  const response = await send('GET', path);
  try {
    return await response.blob();
  } catch {
    throw new Unreachable();
  }
}

export function changePath(workItemId: string): string {
  return `/work-items/${encodeURIComponent(workItemId)}/changes`;
}
