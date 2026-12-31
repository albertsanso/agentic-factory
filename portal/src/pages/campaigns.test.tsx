import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Campaign, CampaignSummary, Session, Specification, WorkItem } from '../api/types';
import { answer, example, expectAccessible, FakeFactory, open, refusal, WORK_ITEM } from '../test/factory';

const PREPARING = '6b3e4c90-1d5f-4e70-a132-4c8d9e0f1a23';
const RUNNING = '4f1c2a7e-9b3d-4c5e-8f10-2a6b7c8d9e01';
const STOPPED = '5a2d3b8f-0c4e-4d6f-9021-3b7c8d9e0f12';

function as(role: string): FakeFactory {
  const fake = new FakeFactory(example<Session>('session', { role }));
  fake.on('GET /campaigns', () => answer(example<CampaignSummary[]>('campaigns')));
  for (const [id, name] of [
    [PREPARING, 'preparing'],
    [RUNNING, 'running'],
    [STOPPED, 'stopped'],
  ]) {
    fake.on(`GET /campaigns/${id ?? ''}`, () => answer(example<Campaign>(`campaign.${name ?? ''}`)));
  }
  return fake;
}

const card = (name: string) => within(screen.getByRole('region', { name }));

async function page(id: string, title: string) {
  const view = open(`/campaigns/${id}`);
  await screen.findByRole('heading', { level: 1, name: title });
  return view;
}

describe('the list and the form of campaigns', () => {
  it('lists them and is reached from the navigation', async () => {
    as('operator');
    const { container } = open('/campaigns');

    expect(await screen.findByRole('link', { name: 'Update jackson' })).toHaveAttribute(
      'href',
      `/campaigns/${PREPARING}`,
    );
    expect(screen.getByRole('link', { name: 'Campaigns' })).toBeVisible();
    expect(screen.getByRole('link', { name: 'New campaign' })).toBeVisible();
    await expectAccessible(container);
  });

  it('moves to what is missing, and sends what was typed with the keyboard', async () => {
    const factory = as('operator');
    factory.on('POST /campaigns', () => answer(example('campaign.preparing'), 201));
    const { container } = open('/campaigns/new');
    const user = userEvent.setup();

    await user.click(await screen.findByRole('button', { name: 'Create and search' }));
    expect(screen.getByLabelText('Title')).toHaveFocus();
    expect(factory.count('POST /campaigns')).toBe(0);

    await user.keyboard('Update jackson');
    await user.type(screen.getByLabelText('Instructions'), 'Move on');
    await user.type(screen.getByLabelText('Acceptance criteria'), 'No old version{Enter}Tests pass');
    await user.selectOptions(screen.getByLabelText('What makes a repository affected'), 'dependency');
    await user.type(screen.getByLabelText('Name of the dependency'), 'a:b');
    await expectAccessible(container);
    await user.keyboard('{Enter}');

    await waitFor(() => {
      expect(factory.count('POST /campaigns')).toBe(1);
    });
    expect(factory.sent('POST /campaigns')[0]?.body).toMatchObject({
      title: 'Update jackson',
      criteria: ['No old version', 'Tests pass'],
      search: { kind: 'dependency', ecosystem: 'Maven', name: 'a:b', version: '' },
      limits: { maxOpen: null },
      budgetUsd: null,
    });
  });
});

describe('the repositories of a campaign that is prepared', () => {
  it('shows the search, marks what needs its own specification and what cannot be chosen', async () => {
    as('operator');
    const { container } = await page(PREPARING, 'Update jackson');

    expect(screen.getByText('Searching: 5 of 6 done.')).toBeVisible();
    expect(screen.getByText('Needs a specification of its own')).toBeVisible();
    expect(screen.queryByRole('checkbox', { name: 'Choose legacy' })).not.toBeInTheDocument();
    expect(screen.getByText('It does not deliver pull requests')).toBeVisible();
    expect(screen.getByText(/These build files cannot be read/)).toBeVisible();
    await expectAccessible(container);
  });

  it('saves a repository that the search does not know, for the revision that was seen', async () => {
    const factory = as('operator');
    factory.on(`PUT /campaigns/${PREPARING}/targets`, () => answer(example('campaign.preparing')));
    await page(PREPARING, 'Update jackson');
    const user = userEvent.setup();

    // Nothing to save, and the start is offered for what is saved.
    expect(screen.getByRole('button', { name: 'Save the choice' })).toBeDisabled();
    await user.click(screen.getByRole('checkbox', { name: 'Choose web' }));
    expect(screen.queryByRole('button', { name: 'Start the campaign' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Save the choice' }));

    await waitFor(() => {
      expect(factory.count(`PUT /campaigns/${PREPARING}/targets`)).toBe(1);
    });
    expect(factory.sent(`PUT /campaigns/${PREPARING}/targets`)[0]?.body).toEqual({
      revision: 2,
      targets: ['my-service', 'web'],
      pilot: ['my-service'],
    });
  });

  it('names everything before the start, and shows why a changed campaign was not started', async () => {
    const factory = as('operator');
    factory.on(`POST /campaigns/${PREPARING}/start`, () =>
      refusal(409, 'The campaign changed meanwhile: look at it again'),
    );
    await page(PREPARING, 'Update jackson');
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: 'Start the campaign' }));
    const dialog = within(screen.getByRole('dialog'));
    expect(dialog.getByText(/Starting approves the brief/)).toBeVisible();
    expect(dialog.getByText(/The pilot starts first: my-service/)).toBeVisible();
    expect(dialog.getByText(/At most 3 open per project and 10 in all/)).toBeVisible();
    expect(dialog.getByText(/need a specification of their own/)).toBeVisible();
    await user.click(dialog.getByRole('button', { name: 'Start the campaign' }));

    expect(await dialog.findByText(/changed meanwhile/)).toBeVisible();
    expect(factory.sent(`POST /campaigns/${PREPARING}/start`)[0]?.body).toEqual({ revision: 2 });
  });
});

describe('a started campaign', () => {
  it('shows what needs a person first, with links', async () => {
    as('operator');
    const { container } = await page(RUNNING, 'Move to log4j 2.25');

    const names = card('Repositories')
      .getAllByRole('listitem')
      .map((item) => item.querySelector('strong')?.textContent);
    expect(names).toEqual(['my-service', 'web', 'billing']);
    expect(card('Repositories').getByRole('link', { name: /Pull request 12 of my-service/ })).toBeVisible();
    expect(card('Repositories').getByRole('link', { name: 'Work item of billing' })).toHaveAttribute(
      'href',
      `/work-items/${WORK_ITEM}`,
    );
    expect(screen.getByRole('button', { name: 'Leave out web' })).toBeVisible();
    await expectAccessible(container);
  });

  it('says why it stopped, and what resuming does before it does it', async () => {
    const factory = as('operator');
    factory.on(`POST /campaigns/${STOPPED}/resume`, () => answer(example('campaign.running')));
    await page(STOPPED, 'Replace the old TLS setting');
    const user = userEvent.setup();

    expect(card('Where it stands').getByText('Too many repositories failed.')).toBeVisible();
    await user.click(screen.getByRole('button', { name: 'Resume' }));
    const dialog = within(screen.getByRole('dialog'));
    expect(dialog.getByText(/failures so far no longer count/)).toBeVisible();
    await user.click(dialog.getByRole('button', { name: 'Resume' }));
    expect(factory.count(`POST /campaigns/${STOPPED}/resume`)).toBe(0);
    await user.type(dialog.getByLabelText('Reason'), 'The image is fixed');
    await user.click(dialog.getByRole('button', { name: 'Resume' }));

    await waitFor(() => {
      expect(factory.sent(`POST /campaigns/${STOPPED}/resume`)[0]?.body).toEqual({
        revision: 4,
        reason: 'The image is fixed',
      });
    });
  });

  it('shows an auditor the same without the actions', async () => {
    as('auditor');
    await page(STOPPED, 'Replace the old TLS setting');

    expect(card('Where it stands').getByText('Too many repositories failed.')).toBeVisible();
    expect(screen.queryByRole('button')).not.toHaveTextContent(/Resume|Stop|End/);
    expect(screen.queryByRole('region', { name: 'Steer' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Leave out/ })).not.toBeInTheDocument();
  });
});

describe('campaigns elsewhere in the portal', () => {
  it('shows a requester no entry and, on a work item, the title without a link and the brief', async () => {
    const factory = as('requester');
    factory.workItem('done', { campaign: { id: RUNNING, title: 'Move to log4j 2.25' } } satisfies Partial<WorkItem>);
    factory.on(`GET /work-items/${WORK_ITEM}/specifications`, () => {
      const [version] = example<Specification[]>('specifications.approved');
      return answer([{ ...version, stage: null, runId: null, agentRole: '', approvedBy: 'olga' }]);
    });
    open(`/work-items/${WORK_ITEM}`);

    expect(await screen.findByText(/Part of the campaign/)).toHaveTextContent('Move to log4j 2.25');
    expect(screen.queryByRole('link', { name: 'Move to log4j 2.25' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Campaigns' })).not.toBeInTheDocument();
    expect(await screen.findByText('The brief of its campaign')).toBeVisible();
    expect(card('Specification').queryByText(/In the words of the agent/)).not.toBeInTheDocument();
    expect(factory.count('GET /campaigns')).toBe(0);
  });

  it('links the campaign of a work item for who may read it', async () => {
    as('auditor').workItem('done');
    open(`/work-items/${WORK_ITEM}`);

    expect(await screen.findByRole('link', { name: 'Move to log4j 2.25' })).toHaveAttribute(
      'href',
      `/campaigns/${RUNNING}`,
    );
  });

  it.each([
    ['operator', true, true],
    ['auditor', true, false],
    ['requester', false, false],
  ])('shows on the dashboard of the %s', async (role, listed, needed) => {
    const factory = as(role).dashboard();
    if (role === 'requester') {
      factory.on('GET /overview', () => answer(example('overview', { campaigns: [] })));
    }
    open('/');
    await screen.findByRole('heading', { level: 1, name: 'Dashboard' });
    await screen.findByRole('region', { name: 'Needs you' });

    if (listed) {
      expect(await card('Campaigns').findByRole('link', { name: 'Move to log4j 2.25' })).toBeVisible();
    } else {
      expect(screen.queryByRole('region', { name: 'Campaigns' })).not.toBeInTheDocument();
    }
    const todo = { name: /Look at a stopped campaign: Replace the old TLS setting/ };
    if (needed) {
      expect(await card('Needs you').findByRole('link', todo)).toHaveAttribute('href', `/campaigns/${STOPPED}`);
    } else {
      await waitFor(() => {
        expect(card('Needs you').queryByText('Loading…')).not.toBeInTheDocument();
      });
      expect(card('Needs you').queryByRole('link', todo)).not.toBeInTheDocument();
    }
  });
});
