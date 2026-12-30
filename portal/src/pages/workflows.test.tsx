import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { DraftCheck, Session, WorkflowDraft, WorkflowVersion } from '../api/types';
import { answer, example, expectAccessible, FakeFactory, open, refusal } from '../test/factory';

const OPERATOR = { name: 'olga', role: 'operator', approves: [] } satisfies Session;
const SECURITY = { name: 'sam', role: 'operator', approves: ['security'] } satisfies Session;
const AUDITOR = { name: 'adam', role: 'auditor', approves: [] } satisfies Session;

const DRAFT = '/workflow-drafts/simple';
const VERSION = '/workflow-versions/simple/2.0.1000';

function factoryOf(session: Session, check: Partial<DraftCheck> = {}): FakeFactory {
  const factory = new FakeFactory(session);
  factory.on('GET /workflow-versions', () => answer(example('workflow-versions')));
  factory.on('GET /workflow-drafts', () => answer(example('workflow-drafts')));
  factory.on(`GET ${VERSION}`, () => answer(example('workflow-version')));
  factory.on(`GET ${DRAFT}`, () => answer(example('workflow-draft')));
  factory.on(`GET ${DRAFT}/check`, () => answer({ ...example<DraftCheck>('workflow-check'), ...check }));
  return factory;
}

function region(name: string | RegExp) {
  return within(screen.getByRole('region', { name }));
}

describe('the list of workflows', () => {
  it('shows the versions with where they came from, and the drafts', async () => {
    factoryOf(AUDITOR);
    const { container } = open('/workflows');

    expect(await screen.findByRole('link', { name: 'simple@2.0.1000' })).toBeVisible();
    expect(region('Drafts').getByText('Unpublished changes')).toBeVisible();
    expect(region('standard').getByText('Retired')).toBeVisible();
    expect(region('simple').getByText('From a file')).toBeVisible();
    await expectAccessible(container);
  });

  it('says to a requester who may see it', async () => {
    factoryOf(example<Session>('session'));
    open('/workflows');
    expect(await screen.findByText(/Operators and auditors see workflows/)).toBeVisible();
    expect(screen.queryByRole('link', { name: 'Workflows' })).toBeNull();
  });
});

describe('a version', () => {
  it('shows its definition and publication, with no action for an auditor', async () => {
    factoryOf(AUDITOR);
    const { container } = open('/workflows/simple/2.0.1000');

    expect(await screen.findByRole('region', { name: 'Publication' })).toHaveTextContent('Security looks earlier');
    expect(screen.queryByRole('button', { name: 'Retire' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'New version from this' })).toBeNull();
    await expectAccessible(container);
  });

  it('is retired with a reason', async () => {
    const factory = factoryOf(OPERATOR);
    factory.on(`POST ${VERSION}/retire`, () => answer(example('workflow-version')));
    open('/workflows/simple/2.0.1000');

    await userEvent.click(await screen.findByRole('button', { name: 'Retire' }));
    const dialog = within(screen.getByRole('dialog'));
    expect(dialog.getByText(/payments keep it/)).toBeVisible();
    await userEvent.type(dialog.getByRole('textbox', { name: 'Why' }), 'Mistake');
    await userEvent.click(dialog.getByRole('button', { name: 'Retire' }));

    await waitFor(() => expect(factory.sent(`POST ${VERSION}/retire`)).toHaveLength(1));
    expect(factory.sent(`POST ${VERSION}/retire`)[0]?.body).toEqual({ reason: 'Mistake' });
  });

  it('starts a draft as a copy, and opens one that exists instead of replacing it', async () => {
    const factory = factoryOf(OPERATOR);
    const view = open('/workflows/simple/2.0.1000');

    await userEvent.click(await screen.findByRole('button', { name: 'New version from this' }));

    await waitFor(() => expect(view.address()).toBe('/workflows/simple/draft'));
    expect(factory.sent(`PUT ${DRAFT}`)).toHaveLength(0);
  });

  it('writes the copy of a version under a name of its own', async () => {
    const factory = factoryOf(OPERATOR);
    factory.on('GET /workflow-drafts/team-flow', () => refusal(404, 'none'));
    factory.on('PUT /workflow-drafts/team-flow', () => answer({ revision: 1 }));
    open('/workflows/simple/2.0.1000');

    await userEvent.click(await screen.findByRole('button', { name: 'New workflow from this' }));
    await userEvent.type(screen.getByRole('textbox', { name: 'Name' }), 'team-flow');
    await userEvent.click(screen.getByRole('button', { name: 'Start the draft' }));

    await waitFor(() => expect(factory.sent('PUT /workflow-drafts/team-flow')).toHaveLength(1));
    const version = example<WorkflowVersion>('workflow-version');
    expect(factory.sent('PUT /workflow-drafts/team-flow')[0]?.body).toMatchObject({
      base: 'simple@2.0.1000',
      revision: 0,
      stages: version.stages,
    });
  });
});

describe('the editor', () => {
  it('adds, moves and removes stages with the keyboard, and marks what is demanded', async () => {
    factoryOf(OPERATOR);
    const { container } = open('/workflows/simple/draft');

    await screen.findByRole('region', { name: 'Checks of simple@2.0.1000' });
    screen.getByRole('button', { name: 'Add a stage' }).focus();
    await userEvent.keyboard('{Enter}');
    expect(screen.getByRole('button', { name: '5. stage 5' })).toHaveAttribute('aria-pressed', 'true');
    screen.getByRole('button', { name: 'Move stage 5 up' }).focus();
    await userEvent.keyboard('{Enter}');
    expect(screen.getByRole('button', { name: '4. stage 4' })).toHaveAttribute('aria-pressed', 'true');
    screen.getByRole('button', { name: 'Remove stage 4' }).focus();
    await userEvent.keyboard('{Enter}');
    expect(screen.queryByRole('button', { name: /stage 4$/ })).toBeNull();

    // The only stage with the demanded check keeps it.
    await userEvent.click(screen.getByRole('button', { name: '3. test' }));
    expect(screen.getByRole('checkbox', { name: 'secrets' })).toBeDisabled();
    expect(screen.getAllByText(/the risk class 'high' of the project 'payments'/)[0]).toBeVisible();
    await userEvent.click(screen.getByRole('button', { name: '1. specify' }));
    expect(screen.getByRole('checkbox', { name: 'People decide after this stage' })).toBeDisabled();
    await expectAccessible(container);
  });

  it('sets which gates and scopes need signatures, and saves them', async () => {
    const factory = factoryOf(OPERATOR);
    factory.on(`PUT ${DRAFT}`, () => answer({ revision: 9 }));
    const user = userEvent.setup();
    open('/workflows/simple/draft');

    await user.click(await screen.findByRole('button', { name: '1. specify' }));
    await user.click(screen.getByRole('checkbox', { name: 'Approvals are signed with the password' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(factory.count(`PUT ${DRAFT}`)).toBe(1));
    const body = factory.sent(`PUT ${DRAFT}`)[0]?.body as { stages: { gate: { signature: boolean } | null }[] };
    expect(body.stages[0]?.gate?.signature).toBe(true);
  });

  it('sets who signs off releases, and saves it', async () => {
    const factory = factoryOf(OPERATOR);
    factory.on(`PUT ${DRAFT}`, () => answer({ revision: 9 }));
    const user = userEvent.setup();
    open('/workflows/simple/draft');

    await user.click(await screen.findByRole('checkbox', { name: 'Projects sign off releases' }));
    await user.click(screen.getByRole('checkbox', { name: 'An audit pack is made of each release' }));
    const approvers = screen.getByRole('group', { name: 'Who signs off a release' });
    await user.click(within(approvers).getAllByRole('checkbox')[0] as HTMLElement);
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(factory.count(`PUT ${DRAFT}`)).toBe(1));
    const body = factory.sent(`PUT ${DRAFT}`)[0]?.body as {
      release: { approvers: string[]; signature: boolean; auditPack: boolean };
    };
    expect(body.release.auditPack).toBe(true);
    expect(body.release.signature).toBe(false);
    expect(body.release.approvers).toHaveLength(1);
  });

  it('keeps the entries of a save that is refused, and asks before leaving with them', async () => {
    const factory = factoryOf(OPERATOR);
    factory.on(`PUT ${DRAFT}`, () => refusal(409, 'ann changed the draft after you had read it'));
    const view = open('/workflows/simple/draft');

    const title = await screen.findByRole('textbox', { name: 'Title' });
    await userEvent.type(title, ' more');
    expect(screen.getByRole('button', { name: 'Publish…' })).toBeDisabled();
    await userEvent.click(screen.getByRole('button', { name: 'Save' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('ann changed the draft');
    expect(title).toHaveValue('Ours more');
    await userEvent.click(within(screen.getByRole('navigation', { name: 'Main' })).getByRole('link', { name: 'Workflows' }));
    expect(await screen.findByRole('dialog', { name: 'Leave without saving?' })).toBeVisible();
    await userEvent.click(screen.getByRole('button', { name: 'Stay here' }));
    expect(view.address()).toBe('/workflows/simple/draft');
  });

  it('is read by an auditor without any action', async () => {
    factoryOf(AUDITOR);
    open('/workflows/simple/draft');
    await screen.findByRole('region', { name: 'Stages' });
    expect(screen.queryByRole('button', { name: 'Save' })).toBeNull();
    expect(screen.queryByRole('button', { name: 'Publish…' })).toBeNull();
    expect(screen.getByRole('textbox', { name: 'ID' })).toBeDisabled();
  });
});

describe('the checks', () => {
  it('show a problem at its stage, a violation with its way and what recent work says, as computed', async () => {
    factoryOf(OPERATOR, {
      publishable: false,
      problem: { stage: 'test', message: "Stage 'test' can only return to an earlier stage" },
      violations: [
        { kind: 'CHECK', missing: 'secrets', changedBy: 'fix', way: ['implement', 'test', 'fix'], message: 'Missed' },
      ],
    });
    open('/workflows/simple/draft');

    expect(await screen.findAllByText("Stage 'test' can only return to an earlier stage")).toHaveLength(2);
    expect(screen.getByText('The way: implement → test → fix')).toBeVisible();
    expect(screen.getByRole('button', { name: 'Publish…' })).toBeDisabled();
    const recent = region('Recent work, computed');
    expect(recent.getByText(/No agent ran/)).toBeVisible();
    expect(recent.getByText(/at least \$6\.50/)).toBeVisible();
    expect(recent.getByText('Less scrutiny')).toBeVisible();
  });

  it('say that there is no work yet', async () => {
    const check = example<DraftCheck>('workflow-check');
    factoryOf(OPERATOR, {
      recent: check.recent === null ? null : { ...check.recent, sample: 0, estimate: null },
    });
    open('/workflows/simple/draft');
    expect(await screen.findByText(/No work item has followed this workflow yet/)).toBeVisible();
  });
});

describe('publishing', () => {
  it('names the difference, when each project moves, running work and that security is needed', async () => {
    factoryOf(OPERATOR);
    open('/workflows/simple/draft');

    await userEvent.click(await screen.findByRole('button', { name: 'Publish…' }));
    const dialog = within(screen.getByRole('dialog'));
    expect(dialog.getByText("The check 'tests' is gone")).toBeVisible();
    expect(dialog.getByText(/once its iteration is closed/)).toBeVisible();
    expect(dialog.getByText(/Work that is running keeps the version/)).toBeVisible();
    expect(dialog.getByText(/You do not have it/)).toBeVisible();
    expect(dialog.getByRole('button', { name: 'Publish' })).toBeDisabled();
  });

  it('sends the revision that was checked, and loads again after a refusal', async () => {
    const factory = factoryOf(SECURITY);
    factory.on(`POST ${DRAFT}/publish`, () => refusal(409, 'ann changed the draft after you had read it'));
    open('/workflows/simple/draft');

    await userEvent.click(await screen.findByRole('button', { name: 'Publish…' }));
    const dialog = within(screen.getByRole('dialog'));
    const before = factory.sent(`GET ${DRAFT}`).length;
    await userEvent.type(dialog.getByRole('textbox', { name: 'Why' }), 'Because');
    await userEvent.click(dialog.getByRole('button', { name: 'Publish' }));

    expect(await dialog.findByRole('alert')).toHaveTextContent('ann changed the draft');
    expect(factory.sent(`POST ${DRAFT}/publish`)[0]?.body).toEqual({ revision: 1, reason: 'Because' });
    await waitFor(() => expect(factory.sent(`GET ${DRAFT}`).length).toBeGreaterThan(before));
    expect((example<WorkflowDraft>('workflow-draft')).revision).toBe(1);
  });
});
