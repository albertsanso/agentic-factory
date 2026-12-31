import { act, render } from '@testing-library/react';
import axe from 'axe-core';
import { createMemoryRouter } from 'react-router';
import { expect, vi } from 'vitest';
import { App, routes } from '../App';
import type { Session } from '../api/types';
import { OPEN_STATUSES } from '../components/Status';
import { createSessionClient } from '../shell/session';

const files = import.meta.glob('../api/examples/*.json', { eager: true, import: 'default' });

/** A fresh copy of an example answer, with some fields changed. */
export function example<T>(name: string, changes: Partial<T> = {}): T {
  const found = files[`../api/examples/${name}.json`];
  if (found === undefined) {
    throw new Error(`No example ${name}`);
  }
  const copy = structuredClone(found) as T;
  return Array.isArray(copy) ? copy : { ...copy, ...changes };
}

export const WORK_ITEM = '7c9e6679-7425-40de-944b-e07fc1f90ae7';
export const GATE = '0d0f8d2e-6f4a-3b1a-9a57-2f7f0b9d1c11';
export const DIGEST = '9f2c4a0d6a1f3e7b8c5d2e1f0a9b8c7d6e5f4a3b2c1d0e9f8a7b6c5d4e3f2a1b';

/** Nothing runs, and nothing can be started. */
export const NO_PREVIEW = {
  startable: false,
  state: null,
  startedBy: null,
  startedAt: null,
  endsAt: null,
  version: null,
  next: null,
  reason: null,
  output: null,
  address: null,
};

/** The statuses of open work, as a filter. */
export const OPEN = OPEN_STATUSES.map((status) => `status=${status}`).join('&');

type Answer = Response | Error | Promise<Response>;

export interface Call {
  method: string;
  path: string;
  body: unknown;
  headers: Record<string, string>;
}

export function answer(body: unknown, status = 200): Response {
  return status === 204 ? new Response(null, { status }) : Response.json(body, { status });
}

export function refusal(status: number, detail: string): Response {
  return answer({ status, detail }, status);
}

export function changeAnswer(patch: string | Uint8Array, digest: string | null = DIGEST): Response {
  return new Response(patch as BodyInit, {
    headers: { 'X-Base-Commit': '0123456789abcdef', ...(digest === null ? {} : { 'X-Change-Digest': digest }) },
  });
}

/** Stands in for the control plane: an answer for each call, which a test can replace while the page is open. */
export class FakeFactory {
  readonly calls: Call[] = [];
  private readonly answers = new Map<string, (call: Call) => Answer>();
  /** Whether it answers at all. */
  down = false;

  constructor(session: Session | null = example<Session>('session')) {
    if (session === null) {
      this.on('GET /session', () => refusal(401, 'This needs a valid bearer token'));
    } else {
      this.on('GET /session', () => answer(session));
    }
    this.on('GET /repositories', () => answer(['billing', 'my-service']));
    this.on('GET /projects', () => answer({ projects: [], setup: null }));
    this.on('POST /intents/similar', () => answer([]));
    this.on('GET /gates', () => answer(example('gates')));
    this.on('GET /scope-approvals', () => answer([]));
    this.on('GET /release-approvals', () => answer({ approvals: [] }));
    this.on('GET /agent-decisions', () => answer([]));
    vi.stubGlobal('fetch', (path: string, options: RequestInit) => this.fetch(path, options));
  }

  on(operation: string, respond: (call: Call) => Answer): this {
    this.answers.set(operation, respond);
    return this;
  }

  /** The answers of the dashboard, without a filter. */
  dashboard(): this {
    this.on('GET /overview', () => answer(example('overview')));
    this.on('GET /delivery-figures?days=30', () => answer(example('delivery-figures')));
    this.on(`GET /work-items?${OPEN}&limit=5`, () => answer(example('work-items')));
    return this;
  }

  /** The answers about one work item. */
  workItem(name: string, changes: object = {}): this {
    const path = `/work-items/${WORK_ITEM}`;
    this.on(`GET ${path}`, () => answer(example(`work-item.${name}`, changes)));
    for (const part of ['usage', 'budget', 'risk', 'reports', 'verifications']) {
      this.on(`GET ${path}/${part}`, () => answer(example(part)));
    }
    // The workflow of the other examples has no such stage.
    this.on(`GET ${path}/specifications`, () => answer([]));
    this.on(`GET ${path}/gates`, () => answer([example('gate.changes-requested')]));
    this.on(`GET ${path}/pull-request`, () => refusal(404, 'Delivery was not requested for this work item'));
    this.on(`GET ${path}/preview`, () => answer(NO_PREVIEW));
    this.on(`GET ${path}/release`, () =>
      answer({ releasing: false, project: 'default', number: null, version: null, status: null, deployments: [] }),
    );
    return this;
  }

  count(operation: string): number {
    return this.sent(operation).length;
  }

  sent(operation: string): Call[] {
    return this.calls.filter((call) => `${call.method} ${call.path}` === operation);
  }

  private async fetch(path: string, options: RequestInit): Promise<Response> {
    const call: Call = {
      method: options.method ?? 'GET',
      path,
      body: typeof options.body === 'string' ? (JSON.parse(options.body) as unknown) : undefined,
      headers: options.headers as Record<string, string>,
    };
    this.calls.push(call);
    if (this.down) {
      throw new TypeError('Failed to fetch');
    }
    const respond = this.answers.get(`${call.method} ${path}`);
    const given = respond === undefined ? refusal(404, `No answer for ${call.method} ${path}`) : respond(call);
    if (given instanceof Error) {
      throw given;
    }
    return await given;
  }
}

/** Opens a page of the portal, given without its {@code /portal}. */
export function open(address: string) {
  const router = createMemoryRouter(routes, { initialEntries: [address] });
  const client = createSessionClient();
  const view = render(<App client={client} router={router} />);
  return { ...view, router, client, address: () => router.state.location.pathname + router.state.location.search };
}

/** Lets the timers of the page run, with the answers that come meanwhile. Needs fake timers. */
export async function pass(millis: number) {
  await act(async () => {
    await vi.advanceTimersByTimeAsync(millis);
  });
}

/** Without what needs a layout, which PortalIT checks in a browser. */
export async function expectAccessible(container: Element) {
  const { violations } = await axe.run(container, { rules: { 'color-contrast': { enabled: false } } });
  expect(violations.map(({ id, nodes }) => `${id}: ${nodes.map((node) => node.html).join(' ')}`)).toEqual([]);
}
