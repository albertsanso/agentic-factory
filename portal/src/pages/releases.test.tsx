import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Release, Releases, Session } from '../api/types';
import { answer, example, expectAccessible, FakeFactory, open, refusal, WORK_ITEM } from '../test/factory';

const PATH = '/projects/shop/releases/4';
const PAGE = PATH;

function releaseOf(name: 'draft' | 'in-sign-off', changes: Partial<Release> = {}, session: Partial<Session> = {}) {
  const factory = new FakeFactory(example<Session>('session', session));
  factory.on(`GET ${PATH}`, () => answer(example(`release.${name}`, changes)));
  return factory;
}

const region = (name: string) => screen.findByRole('region', { name });
const password = () => screen.getByLabelText('Your password');

describe('the releases of a project', () => {
  it('lists them, and offers no other one while one is open', async () => {
    const factory = new FakeFactory();
    factory.on('GET /projects/shop/releases', () => answer(example('releases.all')));
    const page = open('/projects/shop/releases');

    expect(await region('All releases')).toHaveTextContent('Waiting for sign-off');
    expect(screen.queryByRole('region', { name: 'Prepare a release' })).toBeNull();
    await expectAccessible(page.container);
  });

  it('says that the workflow has none', async () => {
    const factory = new FakeFactory();
    factory.on('GET /projects/shop/releases', () =>
      answer(example<Releases>('releases.all', { releasing: false, releases: [] })),
    );
    open('/projects/shop/releases');

    expect(await screen.findByText('The workflow of this project says nothing about releases.')).toBeVisible();
    expect(screen.queryByRole('region', { name: 'All releases' })).toBeNull();
  });
});

describe('the page of a release', () => {
  it('names first what holds the sign-off, which cannot be asked for', async () => {
    releaseOf('draft');
    const page = open(PAGE);

    const holds = await region('What holds the sign-off');
    expect(screen.getAllByRole('region')[0]).toBe(holds);
    expect(holds).toHaveTextContent('No test covers AC-2');
    expect(holds).toHaveTextContent('Raise the timeout was not made by the factory');
    expect(holds).toHaveTextContent('Make a statement about it.');
    expect(holds).toHaveTextContent('Wait for the build to pass');
    expect(screen.getByRole('button', { name: 'Submit for sign-off' })).toBeDisabled();
    await expectAccessible(page.container);
  });

  it('sends a statement about the points that were chosen', async () => {
    const user = userEvent.setup();
    const factory = releaseOf('draft');
    factory.on(`POST ${PATH}/statements`, () => answer(example('release.draft')));
    open(PAGE);

    const holds = within(await region('What holds the sign-off'));
    await user.click(holds.getByRole('checkbox', { name: /Raise the timeout/ }));
    await user.type(holds.getByLabelText('Statement'), 'It serves requirement 3.');
    await user.click(holds.getByRole('button', { name: 'State it' }));

    expect(factory.sent(`POST ${PATH}/statements`)[0]?.body).toEqual({
      revision: 6,
      text: 'It serves requirement 3.',
      covers: ['outside:payments:2222222222222222'],
    });
  });

  it('keeps written notes beside the draft of an agent until that is taken', async () => {
    const user = userEvent.setup();
    const factory = releaseOf('draft');
    factory.on(`POST ${PATH}/drafts/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d/take`, () => answer(example('release.draft')));
    open(PAGE);

    const notes = within(await region('Notes'));
    const field = notes.getByLabelText('Notes of the release');
    await user.clear(field);
    await user.type(field, 'My own words');

    const draft = within(notes.getByRole('region', { name: 'Draft of an agent' }));
    expect(draft.getByText('Written by an agent')).toBeVisible();
    expect(draft.getByText('Payments now check the IBAN.')).toBeVisible();
    expect(draft.getByText(/It does not mention: Fix the rounding of fees/)).toBeVisible();
    expect(field).toHaveValue('My own words');

    await user.click(draft.getByRole('button', { name: 'Replace the notes with this draft' }));
    expect(factory.sent(`POST ${PATH}/drafts/9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d/take`)[0]?.body).toEqual({
      revision: 6,
    });
  });

  it('shows what is signed before the button, and signs with the password', async () => {
    const user = userEvent.setup();
    const factory = releaseOf('in-sign-off', {}, { name: 'quinn', approves: ['qa-lead'] });
    factory.on('GET /release-approvals', () => answer(example('release-approvals.all')));
    factory.on('POST /signatures', () => answer({ signature: 'once' }));
    factory.on(`POST ${PATH}/approve`, () => answer(example('release.in-sign-off')));
    const page = open(PAGE);

    const button = await screen.findByRole('button', { name: 'Sign and approve 1.4.0 as qa-lead' });
    for (const name of ['Work items and criteria', 'Statements of people', 'Changes from outside the factory', 'Notes']) {
      expect((await region(name)).compareDocumentPosition(button) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    }
    expect(await region('Sign-off')).toHaveTextContent('signed: “I approve this release as release-manager”');
    await expectAccessible(page.container);

    await user.type(password(), 'secret');
    await user.click(button);

    expect(factory.sent('POST /signatures')[0]?.body).toMatchObject({ password: 'secret', subject: 'release:shop/4' });
    expect(factory.sent(`POST ${PATH}/approve`)[0]?.body).toMatchObject({ role: 'qa-lead', signature: 'once' });
    expect(password()).toHaveValue('');
  });

  it('shows the list of changes where nobody wrote notes', async () => {
    releaseOf('in-sign-off');
    open(PAGE);

    expect(await region('Notes')).toHaveTextContent('Validate the IBAN checksum (#12)');
    expect(await region('Changes from outside the factory')).toHaveTextContent('Raise the timeout');
  });

  it('decides nothing with a wrong password, and keeps the comment', async () => {
    const user = userEvent.setup();
    const factory = releaseOf('in-sign-off');
    factory.on('GET /release-approvals', () => answer(example('release-approvals.all')));
    factory.on('POST /signatures', () => refusal(403, 'That is not your password'));
    open(PAGE);

    await user.type(await screen.findByLabelText('Comment'), 'Looks right');
    await user.type(password(), 'wrong');
    await user.click(screen.getByRole('button', { name: /Sign and approve/ }));

    expect(await screen.findByText(/That is not your password/)).toBeVisible();
    expect(factory.count(`POST ${PATH}/approve`)).toBe(0);
    expect(screen.getByLabelText('Comment')).toHaveValue('Looks right');
  });

  it('shows deployments, what is not in production and what came before the sign-off', async () => {
    const factory = new FakeFactory();
    factory.on(`GET ${PATH}`, () => answer(example('release.problem')));
    open(PAGE);

    const deployments = await region('Deployments');
    expect(deployments).toHaveTextContent('Not in production yet: ledger.');
    expect(deployments).toHaveTextContent('Reported by pipeline');
    expect(deployments).toHaveTextContent('This came before the sign-off.');
  });

  it('lets an auditor download the pack and change nothing', async () => {
    releaseOf('in-sign-off', {}, { name: 'aud', role: 'auditor', approves: [] });
    open(PAGE);

    expect(await region('Audit pack')).toHaveTextContent('Download the audit pack');
    const buttons = screen.getAllByRole('button').map((button) => button.textContent);
    expect(buttons.filter((name) => !/^(Download|Sign out)/.test(name ?? ''))).toEqual([]);
  });
});

describe('decisions about releases', () => {
  it('are with the others, and in the number on every page', async () => {
    const factory = new FakeFactory();
    factory.on('GET /gates', () => answer([]));
    factory.on('GET /release-approvals', () => answer(example('release-approvals.all')));
    open('/approvals');

    expect(await screen.findByRole('link', { name: 'Release 1.4.0' })).toBeVisible();
    expect(screen.getByRole('navigation', { name: 'Main' })).toHaveTextContent('1 waits for you');
  });
});

describe('the release of a work item', () => {
  function workItem(release: object) {
    const factory = new FakeFactory().workItem('done');
    factory.on(`GET /work-items/${WORK_ITEM}/release`, () => answer(release));
    open(`/work-items/${WORK_ITEM}`);
  }

  it('is named', async () => {
    workItem(example('work-item-release.released'));

    expect(await region('Release')).toHaveTextContent('In release 1.4.0');
    expect(screen.getByRole('region', { name: 'Release' })).toHaveTextContent('Deployed to production');
  });

  it('is said to be missing where the project releases', async () => {
    workItem(example('work-item-release.released', { number: null, version: null, status: null, deployments: [] }));

    expect(await region('Release')).toHaveTextContent('merged and in no release yet');
  });

  it('is not spoken of in a project without releases', async () => {
    workItem({ releasing: false, project: 'default', number: null, version: null, status: null, deployments: [] });

    await region('Approvals');
    expect(screen.queryByRole('region', { name: 'Release' })).toBeNull();
  });
});
