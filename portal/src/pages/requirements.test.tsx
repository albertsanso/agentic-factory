import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Backlog, Requirement, Session } from '../api/types';
import { answer, example, expectAccessible, FakeFactory, open, refusal, WORK_ITEM } from '../test/factory';

const AUDITOR = { name: 'adam', role: 'auditor', approves: [] } satisfies Session;
const API = '/projects/payments/requirements';

function factoryOf(requirement = 'running', changes: Partial<Requirement> = {}, session?: Session): FakeFactory {
  const factory = new FakeFactory(session);
  factory.on('GET /projects/payments', () => answer(example('project')));
  factory.on(`GET ${API}`, () =>
    answer(example<Backlog>('requirements', session === undefined ? {} : { writable: false })),
  );
  const shown = example<Requirement>(`requirement.${requirement}`, changes);
  factory.on(`GET ${API}/118`, () => answer(session === undefined ? shown : { ...shown, actions: [] }));
  return factory;
}

function region(name: string) {
  return within(screen.getByRole('region', { name }));
}

describe('the backlog', () => {
  it('shows a member the requirements in the order of the factory', async () => {
    factoryOf();
    const { container } = open('/projects/payments/backlog');

    const links = await screen.findAllByRole('link', { name: /^1\d\d: / });
    expect(links.map((link) => link.textContent)).toEqual([
      '101: Invoices that everybody can read',
      '118: Round the totals of an invoice',
      '120: Store the currency of an invoice',
      '121: Show the discount',
    ]);
    const items = screen.getAllByRole('listitem');
    expect(items[1]).toHaveTextContent('2 of 4 criteria covered · 2 work items');
    expect(items[1]).toHaveTextContent('In progress');
    expect(items[3]).toHaveTextContent('No priority');
    expect(items[3]).toHaveTextContent('Not estimated: counts as one work item');
    expect(screen.getByRole('link', { name: 'Write a requirement' })).toBeVisible();
    await expectAccessible(container);
  });

  it('offers an auditor nothing to do', async () => {
    factoryOf('running', {}, AUDITOR);
    const { container } = open('/projects/payments/backlog');
    expect(await screen.findByText(/Round the totals/)).toBeVisible();
    expect(screen.queryByRole('link', { name: 'Write a requirement' })).toBeNull();
    await expectAccessible(container);
  });

  it('says that it is empty, and why the default project has none', async () => {
    const factory = factoryOf();
    factory.on(`GET ${API}`, () => answer({ requirements: [], writable: true, reason: null }));
    factory.on('GET /projects/default/requirements', () => answer(example('requirements.default')));
    const page = open('/projects/payments/backlog');
    expect(await screen.findByText('Nobody has written a requirement yet.')).toBeVisible();
    await expectAccessible(page.container);
    page.unmount();
    open('/projects/default/backlog');
    expect(await screen.findByText(/The default project has no requirements/)).toBeVisible();
    expect(screen.queryByRole('link', { name: 'Write a requirement' })).toBeNull();
  });

  it('knows no project that somebody may not see', async () => {
    factoryOf().on('GET /projects/other/requirements', () => refusal(404, 'There is no such project'));
    open('/projects/other/backlog');
    expect(await screen.findByRole('heading', { name: 'There is no such project' })).toBeVisible();
  });
});

describe('the page of a requirement', () => {
  it('shows what covers each criterion, its work and its versions', async () => {
    factoryOf();
    const { container } = open('/projects/payments/requirements/118');

    expect(await screen.findByRole('heading', { level: 1, name: '118: Round the totals of an invoice' })).toBeVisible();
    const criteria = region('Acceptance criteria').getAllByRole('listitem');
    expect(criteria[0]).toHaveTextContent('Covered by a test');
    expect(criteria[0]).toHaveTextContent('RoundingTest.halvesRoundUp');
    expect(criteria[2]).toHaveTextContent('No test covers it');
    expect(region('Acceptance criteria').getByText(/deployments are not recorded/)).toBeVisible();
    const work = region('Work items');
    expect(work.getByText('Version 3, for AC-3, AC-4. Waits for S1')).toBeVisible();
    expect(work.getByRole('link', { name: 'Round the total' })).toHaveAttribute('href', `/work-items/${WORK_ITEM}`);
    expect(work.getByRole('link', { name: 'Pull request #57' })).toHaveAttribute(
      'href',
      'https://github.com/acme/billing/pull/57',
    );
    expect(region('Earlier versions').getAllByRole('group')).toHaveLength(2);
    expect(region('Waits for').getByRole('link', { name: /120/ })).toBeVisible();
    expect(screen.queryByRole('button', { name: /Start/ })).toBeNull();
    await expectAccessible(container);
  });

  it('shows an auditor everything without any action', async () => {
    factoryOf('new', {}, AUDITOR);
    const { container } = open('/projects/payments/requirements/118');
    expect(await screen.findByText('Priority 10, owned by ann.')).toBeVisible();
    const page = within(screen.getByRole('main'));
    expect(page.queryByRole('button')).toBeNull();
    expect(page.queryByRole('link', { name: /Write|Split/ })).toBeNull();
    await expectAccessible(container);
  });

  it('shows an epic with what is below it', async () => {
    factoryOf('epic');
    const { container } = open('/projects/payments/requirements/118');
    expect(await screen.findByRole('region', { name: 'Features and stories' })).toHaveTextContent('Round the totals');
    expect(screen.queryByRole('region', { name: 'Work items' })).toBeNull();
    expect(screen.queryByText(/cannot start/)).toBeNull();
    await expectAccessible(container);
  });

  it('says why it cannot start', async () => {
    factoryOf('new', { obstacle: 'Requirement 118 names no repository yet', actions: ['WRITE'] });
    open('/projects/payments/requirements/118');
    expect(await screen.findByText(/Its work cannot start: Requirement 118 names no repository yet/)).toBeVisible();
  });

  it('starts once, however often the button is pressed', async () => {
    const factory = factoryOf('new');
    let release: (response: Response) => void = () => undefined;
    factory.on(`POST ${API}/121/start`, () => new Promise((resolve) => (release = resolve)));
    const user = userEvent.setup();
    open('/projects/payments/requirements/118');
    await user.dblClick(await screen.findByRole('button', { name: 'Start its 1 work item' }));
    release(answer(example('requirement.running')));
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Start its/ })).toBeEnabled();
    });
    await user.click(screen.getByRole('button', { name: /Start its/ }));
    expect(factory.sent(`POST ${API}/121/start`).map(({ body }) => body)).toEqual([{ version: 1 }]);
  });

  it('changes its place with the revision that was read, and shows a refusal', async () => {
    const factory = factoryOf();
    factory.on(`PATCH ${API}/118`, () => refusal(409, 'Somebody else changed the requirement in the meantime. Read it again'));
    const user = userEvent.setup();
    open('/projects/payments/requirements/118');
    const priority = await screen.findByLabelText('Priority');
    await user.clear(priority);
    await user.type(priority, 'first');
    await user.click(screen.getByRole('button', { name: 'Save its place' }));
    expect(screen.getByText('Enter a whole number.')).toBeVisible();
    expect(factory.count(`PATCH ${API}/118`)).toBe(0);
    await user.clear(priority);
    await user.click(screen.getByRole('button', { name: 'Save its place' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Somebody else changed the requirement');
    expect(factory.sent(`PATCH ${API}/118`)[0]?.body).toEqual({ revision: 7, priority: null, owner: 'ann', parent: 101 });
  });
});

describe('writing a requirement', () => {
  it('sends what was entered, with the keyboard alone', async () => {
    const factory = factoryOf();
    factory.on(`POST ${API}`, () => answer(example('requirement.running'), 201));
    const user = userEvent.setup();
    const page = open('/projects/payments/requirements/new');
    await screen.findByLabelText('Title');
    await user.click(screen.getByRole('button', { name: 'Save the requirement' }));
    expect(screen.getByLabelText('Title')).toHaveFocus();
    expect(screen.getByText('Name what the product must do.')).toBeVisible();

    await user.keyboard('Round totals{Tab}Two decimals{Tab}');
    await user.selectOptions(screen.getByLabelText('Repository'), 'billing');
    await user.type(screen.getByLabelText('Depends on'), '3, x');
    await user.click(screen.getByRole('button', { name: 'Add a criterion' }));
    await user.type(screen.getByLabelText('What must be true'), 'Halves round up');
    await expectAccessible(page.container);
    await user.click(screen.getByRole('button', { name: 'Save the requirement' }));
    expect(screen.getByLabelText('Depends on')).toHaveFocus();
    await user.clear(screen.getByLabelText('Depends on'));
    await user.type(screen.getByLabelText('Depends on'), '3, 7');
    await user.click(screen.getByRole('button', { name: 'Save the requirement' }));

    await waitFor(() => {
      expect(page.address()).toBe('/projects/payments/requirements/118');
    });
    expect(factory.sent(`POST ${API}`)[0]?.body).toEqual({
      level: 'story',
      title: 'Round totals',
      description: 'Two decimals',
      repository: 'billing',
      dependsOn: [3, 7],
      criteria: [{ id: 'AC-1', text: 'Halves round up' }],
    });
  });

  it('asks nothing of an epic that it cannot have', async () => {
    factoryOf();
    const user = userEvent.setup();
    open('/projects/payments/requirements/new');
    await user.selectOptions(await screen.findByLabelText('Level'), 'epic');
    expect(screen.queryByLabelText('Repository')).toBeNull();
    expect(screen.queryByLabelText('Depends on')).toBeNull();
  });

  it('names the work that keeps the old version before anything is saved', async () => {
    const factory = factoryOf();
    const { container } = open('/projects/payments/requirements/118/change');
    const kept = await screen.findByRole('region', { name: 'Work that keeps its version' });
    expect(kept).toHaveTextContent('Export the rounded total, version 3, for AC-3, AC-4');
    expect(kept).not.toHaveTextContent('Round the total,');
    expect(factory.count(`POST ${API}/118/versions`)).toBe(0);
    await expectAccessible(container);
  });

  it('is refused for an outdated version, and what was typed stays', async () => {
    const factory = factoryOf();
    factory.on(`POST ${API}/118/versions`, () => refusal(409, 'Version 4 is the latest one by now.'));
    const user = userEvent.setup();
    open('/projects/payments/requirements/118/change');
    const title = await screen.findByLabelText('Title');
    await user.clear(title);
    await user.type(title, 'Mine');
    await user.click(screen.getByRole('button', { name: 'Save version 4' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Version 4 is the latest one by now.');
    expect(title).toHaveValue('Mine');
    expect(factory.sent(`POST ${API}/118/versions`)[0]?.body).toMatchObject({ basedOn: 3, dependsOn: [120] });
  });
});

describe('splitting a requirement', () => {
  it('shows a refusal at the criterion that it is about', async () => {
    const factory = factoryOf('new');
    factory.on(`PUT ${API}/121/versions/1/split`, () =>
      answer({ status: 400, detail: 'No work item serves the criterion AC-2', subject: 'AC-2' }, 400),
    );
    const user = userEvent.setup();
    const page = open('/projects/payments/requirements/118/split');
    const first = within(await screen.findByRole('group', { name: 'Work item S1' }));
    await user.click(first.getByRole('checkbox', { name: 'AC-2' }));
    const criteria = region('Criteria').getAllByRole('listitem');
    expect(criteria[1]).toHaveTextContent('No work item serves it');
    await user.click(screen.getByRole('button', { name: 'Save the split' }));
    expect(await within(criteria[1] as HTMLElement).findByRole('alert')).toHaveTextContent('serves the criterion AC-2');
    expect(screen.getAllByRole('alert')).toHaveLength(1);
    await expectAccessible(page.container);

    await user.click(screen.getByRole('button', { name: 'Add a work item' }));
    expect(screen.queryByRole('alert')).not.toBeNull();
    const second = within(screen.getByRole('group', { name: 'Work item S2' }));
    await user.type(second.getByLabelText('Title'), 'Negative totals');
    await user.click(second.getByRole('checkbox', { name: 'AC-2' }));
    await user.click(second.getByRole('checkbox', { name: 'S1' }));
    expect(screen.queryByRole('alert')).toBeNull();
    factory.on(`PUT ${API}/121/versions/1/split`, () => answer(example('requirement.new')));
    await user.click(screen.getByRole('button', { name: 'Save the split' }));
    await waitFor(() => {
      expect(page.address()).toBe('/projects/payments/requirements/121');
    });
    expect(factory.sent(`PUT ${API}/121/versions/1/split`)[1]?.body).toEqual({
      revision: 2,
      slices: [
        { id: 'S1', title: 'Round the totals of an invoice', text: '', criteria: ['AC-1'], dependsOn: [] },
        { id: 'S2', title: 'Negative totals', text: '', criteria: ['AC-2'], dependsOn: ['S1'] },
      ],
    });
  });

  it('is not offered once work has started', async () => {
    factoryOf('running');
    open('/projects/payments/requirements/118/split');
    expect(await screen.findByText(/It cannot be split now/)).toBeVisible();
    expect(within(screen.getByRole('main')).queryByRole('textbox')).toBeNull();
  });
});

it('names the requirement on the page of a work item', async () => {
  new FakeFactory().workItem('specified');
  open(`/work-items/${WORK_ITEM}`);
  const link = await screen.findByRole('link', { name: 'requirement 118' });
  expect(link).toHaveAttribute('href', expect.stringMatching(/^\/projects\/.+\/requirements\/118$/));
  expect(link.parentElement).toHaveTextContent('Implements AC-1, AC-2 of requirement 118, version 3, in iteration 14.');
});
