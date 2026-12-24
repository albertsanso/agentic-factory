import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { Session } from '../api/types';
import { answer, example, expectAccessible, FakeFactory, open, pass, refusal, WORK_ITEM } from '../test/factory';
import { pageToOpen } from './Login';

const PASSWORD = 'correct horse battery';

async function fillIn(user: ReturnType<typeof userEvent.setup>, password: string, within_ = within(document.body)) {
  await user.type(await within_.findByLabelText('User name'), 'ann');
  await user.type(within_.getByLabelText('Password'), password);
}

describe('signing in', () => {
  it('leads from a link through the login screen to its page', async () => {
    const factory = new FakeFactory(null).workItem('running');
    factory.on('POST /session', () => answer(example('session')));
    const page = open(`/work-items/${WORK_ITEM}?a=b`);
    const user = userEvent.setup();

    const field = await screen.findByLabelText('Password');
    expect(field).toHaveAttribute('type', 'password');
    expect(factory.calls.map((call) => call.path)).toEqual(['/session']);
    await expectAccessible(page.container);
    await fillIn(user, PASSWORD);
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByRole('heading', { level: 1, name: /Validate the IBAN checksum/ })).toBeVisible();
    expect(page.address()).toBe(`/work-items/${WORK_ITEM}?a=b`);
    expect(factory.sent('POST /session')[0]).toMatchObject({
      body: { name: 'ann', password: PASSWORD },
      headers: { 'X-Asf-Portal': '1' },
    });
  });

  it('opens only pages of the portal afterwards', () => {
    expect(pageToOpen('/approvals?x=1')).toBe('/approvals?x=1');
    for (const elsewhere of ['//evil.example', '/\\evil.example', 'https://evil.example', '/a\\b', 'javascript:alert(1)', '', null, '/login?to=/login']) {
      expect(pageToOpen(elsewhere)).toBe('/');
    }
  });

  it('says that a name or password is wrong, and nothing else', async () => {
    const factory = new FakeFactory(null);
    factory.on('POST /session', () => refusal(401, 'some detail of the server'));
    open('/');
    const user = userEvent.setup();

    await fillIn(user, 'nonsense');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));

    expect(await screen.findByText('The user name or the password is wrong.')).toBeVisible();
    expect(screen.queryByText(/some detail/)).toBeNull();
    expect(screen.getByLabelText('Password')).toHaveFocus();
    expect(screen.getByLabelText('User name')).toHaveValue('ann');
  });

  it('names what is missing without asking the factory, and says when to try again', async () => {
    const factory = new FakeFactory(null);
    factory.on('POST /session', () => refusal(429, 'Too many attempts'));
    open('/');
    const user = userEvent.setup();
    const send = await screen.findByRole('button', { name: 'Sign in' });

    await user.click(send);
    expect(screen.getByText('Enter your user name.')).toBeVisible();
    expect(screen.getByLabelText('User name')).toHaveFocus();
    await user.type(screen.getByLabelText('User name'), 'ann');
    await user.click(send);
    expect(screen.getByText('Enter your password.')).toBeVisible();
    expect(screen.getByLabelText('Password')).toHaveFocus();
    expect(factory.count('POST /session')).toBe(0);

    await user.type(screen.getByLabelText('Password'), PASSWORD);
    await user.click(send);
    expect(await screen.findByText('Too many attempts. Wait half a minute, and try again.')).toBeVisible();
  });

  it('leaves the password in neither storage of the browser, nor in the page', async () => {
    const factory = new FakeFactory(null);
    factory.on('POST /session', () => answer(example('session'))).dashboard();
    const page = open('/');
    const user = userEvent.setup();

    await fillIn(user, PASSWORD);
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    await screen.findByRole('heading', { name: 'Dashboard' });

    expect(JSON.stringify({ ...localStorage })).not.toContain(PASSWORD);
    expect(JSON.stringify({ ...sessionStorage })).not.toContain(PASSWORD);
    expect(document.documentElement.outerHTML).not.toContain(PASSWORD);
    expect(JSON.stringify(page.client.getQueryCache().getAll().map((query) => query.state))).not.toContain(PASSWORD);
    expect(JSON.stringify(page.client.getMutationCache().getAll())).not.toContain(PASSWORD);
    expect(document.cookie).toBe('');
  });

  it('signs out, and shows nothing of the factory afterwards', async () => {
    const factory = new FakeFactory();
    factory.on('GET /work-items', () => answer(example('work-items')));
    factory.on('DELETE /session', () => answer(null, 204));
    const page = open('/work-items');
    const user = userEvent.setup();
    await screen.findByText('Add a health check');

    await user.click(screen.getByRole('button', { name: 'Sign out' }));

    expect(await screen.findByLabelText('Password')).toBeVisible();
    expect(page.address()).toBe('/login');
    expect(screen.queryByText('Add a health check')).toBeNull();
    expect(factory.count('DELETE /session')).toBe(1);
  });

  it('says so if signing out did not work', async () => {
    const factory = new FakeFactory();
    factory.on('GET /work-items', () => answer(example('work-items')));
    factory.on('DELETE /session', () => new TypeError('Failed to fetch'));
    open('/work-items');
    await screen.findByText('Add a health check');

    await userEvent.setup().click(screen.getByRole('button', { name: 'Sign out' }));

    expect(await screen.findByText(/You are still signed in/)).toBeVisible();
  });

  it('asks to sign in again when the session ends while a text is written, and keeps the text', async () => {
    const factory = new FakeFactory();
    let signedIn = false;
    factory.on('POST /intents', () =>
      signedIn ? answer(example('work-item.running'), 202) : refusal(401, 'This needs a valid bearer token'),
    );
    factory.on('POST /session', () => {
      signedIn = true;
      return answer(example('session'));
    });
    factory.workItem('running');
    const page = open('/new');
    const user = userEvent.setup();
    await user.selectOptions(await screen.findByLabelText('Repository'), await screen.findByText('my-service'));
    await user.type(screen.getByLabelText('What should change?'), 'A long text');
    await user.click(screen.getByRole('button', { name: 'Submit' }));

    const dialog = await screen.findByRole('dialog', { name: 'Sign in again' });
    expect(page.address()).toBe('/new');
    await fillIn(user, PASSWORD, within(dialog));
    await user.click(within(dialog).getByRole('button', { name: 'Sign in' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).toBeNull();
    });
    expect(screen.getByLabelText('What should change?')).toHaveValue('A long text');
    await user.click(screen.getByRole('button', { name: 'Submit' }));
    await waitFor(() => {
      expect(page.address()).toBe(`/work-items/${WORK_ITEM}`);
    });
  });
});

describe('the shell', () => {
  it('shows who is signed in and how many gates wait, on every page', async () => {
    new FakeFactory().on('GET /work-items', () => answer(example('work-items')));
    const page = open('/work-items');

    expect(await screen.findByText('ann', { selector: 'aside *' })).toBeVisible();
    expect(screen.getByText('requester')).toBeVisible();
    expect(await screen.findByRole('link', { name: /Approvals\s*, 1 waits for you/ })).toBeVisible();
    await screen.findByText('Add a health check');
    await expectAccessible(page.container);
  });

  it('polls, but not while the tab is hidden, and at once when it is shown again', async () => {
    vi.useFakeTimers();
    const factory = new FakeFactory();
    factory.on('GET /work-items', () => answer(example('work-items')));
    open('/work-items');
    await pass(100);
    expect(factory.count('GET /gates')).toBe(1);
    await pass(5_000);
    expect(factory.count('GET /gates')).toBe(2);
    expect(factory.count('GET /work-items')).toBe(2);

    show('hidden');
    await pass(60_000);
    expect(factory.count('GET /gates')).toBe(2);
    expect(factory.count('GET /work-items')).toBe(2);

    show('visible');
    await pass(10);
    expect(factory.count('GET /gates')).toBe(3);
    show(null);
  });

  it('keeps the page when the factory does not answer, says since when, and waits longer between tries', async () => {
    vi.useFakeTimers({ now: new Date('2026-12-15T10:00:00') });
    const factory = new FakeFactory();
    factory.on('GET /work-items', () => answer(example('work-items')));
    open('/work-items');
    await pass(100);
    factory.down = true;
    await pass(5_000);

    expect(screen.getByText('Out of date since 10:00:00.')).toBeVisible();
    expect(screen.getByText('Add a health check')).toBeVisible();
    await pass(10 * 60_000);
    const before = factory.count('GET /gates');
    await pass(10 * 60_000);
    expect(factory.count('GET /gates') - before).toBeLessThanOrEqual(11);
    expect(factory.count('GET /gates') - before).toBeGreaterThanOrEqual(9);
    expect(screen.getByText('Add a health check')).toBeVisible();

    factory.down = false;
    await pass(61_000);
    expect(screen.queryByText(/Out of date/)).toBeNull();
    const again = factory.count('GET /gates');
    await pass(10_000);
    expect(factory.count('GET /gates') - again).toBe(2);
  });

  it('says that there is no such page', async () => {
    new FakeFactory();
    open('/nothing');
    expect(await screen.findByRole('heading', { name: 'There is no such page' })).toBeVisible();
  });

  it('offers no work to an auditor', async () => {
    new FakeFactory({ ...example<Session>('session'), role: 'auditor' });
    open('/new');
    expect(await screen.findByText(/As auditor you can read everything/)).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Submit' })).toBeNull();
  });
});

function show(state: 'hidden' | 'visible' | null) {
  if (state === null) {
    Reflect.deleteProperty(document, 'visibilityState');
    return;
  }
  Object.defineProperty(document, 'visibilityState', { value: state, configurable: true });
  fireEvent(document, new Event('visibilitychange', { bubbles: true }));
}
