import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { DeliveryFigures, FigureWork, OpenGate, Overview, ScopeApproval, Session } from '../api/types';
import { answer, example, expectAccessible, FakeFactory, GATE, open, OPEN, pass, refusal, WORK_ITEM } from '../test/factory';

function card(name: string) {
  return within(screen.getByRole('region', { name }));
}

/** Opens the dashboard and waits until nothing is loading any more. */
async function openDashboard(address = '/') {
  const page = open(address);
  await screen.findByRole('heading', { level: 1, name: 'Dashboard' });
  await waitFor(() => {
    expect(screen.queryByText('Loading…')).toBeNull();
  });
  return page;
}

function overview(changes: Partial<Overview> = {}): Overview {
  return example<Overview>('overview', changes);
}

describe('the dashboard', () => {
  it('is the first page, and the first in the navigation', async () => {
    new FakeFactory().dashboard();
    const page = await openDashboard();

    expect(page.address()).toBe('/');
    const [first] = within(screen.getByRole('navigation', { name: 'Main' })).getAllByRole('link');
    expect(first).toHaveTextContent('Dashboard');
    expect(first).toHaveAttribute('aria-current', 'page');
    expect(card('Newest open work').getByText('Add a health check')).toBeVisible();
    await expectAccessible(page.container);
  });

  it('lists what the reader is to do, the longest waiting first, each with its link', async () => {
    new FakeFactory()
      .dashboard()
      .on('GET /scope-approvals', () => answer(example<ScopeApproval[]>('scope-approvals').slice(0, 1)));
    await openDashboard();

    const todos = card('Needs you').getAllByRole('link');
    expect(todos.map((todo) => todo.textContent)).toEqual([
      'Decide about the change: Validate the IBAN checksum in the payment form',
      'Answer or retry: Validate the IBAN checksum in the payment form',
      'Decide about the scope of iteration 14: Invoices are right and arrive on the same day',
    ]);
    expect(todos.map((todo) => todo.getAttribute('href'))).toEqual([
      `/approvals/${GATE}`,
      `/work-items/${WORK_ITEM}`,
      '/projects/payments/iterations/14',
    ]);
    expect(card('Needs you').getByText(/Which country codes are allowed/)).toBeVisible();
  });

  it('names a specification and a retry as such, and an unknown time as the longest possible', async () => {
    const [gate] = example<OpenGate[]>('gates');
    const { items } = overview().blocked;
    new FakeFactory()
      .dashboard()
      .on('GET /gates', () => answer([{ ...gate, subject: 'SPECIFICATION' }]))
      .on('GET /overview', () =>
        answer(overview({ blocked: { count: 25, items: items.map((item) => ({ ...item, actions: ['RETRY'], exact: false })) } })),
      );
    await openDashboard();

    expect(card('Needs you').getByText(/^Decide about the specification/)).toBeVisible();
    expect(card('Needs you').getByText(/^Retry:/)).toBeVisible();
    expect(card('Needs you').getByText(/waiting for at most/)).toBeVisible();
    expect(card('Needs you').getByRole('link', { name: 'All 25 blocked work items' })).toHaveAttribute(
      'href',
      '/work-items?status=BLOCKED',
    );
  });

  it('says that nothing needs an auditor, and shows them the counts', async () => {
    new FakeFactory({ ...example<Session>('session'), role: 'auditor' })
      .dashboard()
      .on('GET /gates', () => answer([]))
      .on('GET /overview', () => answer(overview({ blocked: { count: 0, items: [] } })));
    await openDashboard();

    expect(card('Needs you').getByText('Nothing needs you now.')).toBeVisible();
    expect(card('Open work by stage').getByText(/9 open work items/)).toBeVisible();
  });

  it('drops what somebody else decided while the page is open', async () => {
    vi.useFakeTimers();
    let decided = false;
    new FakeFactory()
      .dashboard()
      .on('GET /gates', () => answer(decided ? [] : example('gates')))
      .on('GET /overview', () => answer(overview({ blocked: { count: 0, items: [] } })));
    open('/');
    await pass(100);
    expect(card('Needs you').getByText(/^Decide about the change/)).toBeVisible();

    decided = true;
    await pass(5_000);
    expect(card('Needs you').getByText('Nothing needs you now.')).toBeVisible();
  });

  it('leads a new factory to the form for intents, and shows no figure', async () => {
    new FakeFactory()
      .dashboard()
      .on('GET /overview', () =>
        answer({ open: 0, awaitingDecision: 0, stages: [], blocked: { count: 0, items: [] }, iterations: [], campaigns: [] }),
      )
      .on('GET /work-items?limit=1', () => answer({ items: [], next: null }));
    const page = open('/');

    const empty = await screen.findByRole('region', { name: 'There is no work yet' });
    expect(within(empty).getByRole('link', { name: 'New intent' })).toHaveAttribute('href', '/new');
    expect(screen.queryByRole('region', { name: 'Delivery' })).toBeNull();
    expect(page.container).not.toHaveTextContent(/\$|%|\b0\b/);
    await expectAccessible(page.container);
  });

  it('is no new factory if all work has ended', async () => {
    new FakeFactory()
      .dashboard()
      .on('GET /overview', () => answer(overview({ open: 0, awaitingDecision: 0, stages: [] })))
      .on('GET /work-items?limit=1', () => answer(example('work-items')));
    await openDashboard();

    expect(card('Open work by stage').getByText('No work is open.')).toBeVisible();
    expect(screen.getByRole('region', { name: 'Delivery' })).toBeVisible();
  });

  it.each([
    ['the figures', 'GET /delivery-figures?days=30', 'Delivery'],
    ['the newest work', `GET /work-items?${OPEN}&limit=5`, 'Newest open work'],
    ['the open gates', 'GET /gates', 'Needs you'],
    ['the overview', 'GET /overview', 'Open work by stage'],
  ])('shows the other parts if %s cannot be loaded', async (_, operation, broken) => {
    new FakeFactory().dashboard().on(operation, () => refusal(500, 'Something is wrong'));
    await openDashboard();

    expect(card(broken).getByRole('alert')).toHaveTextContent('Something is wrong');
    for (const other of ['Delivery', 'Newest open work', 'Open work by stage'].filter((name) => name !== broken)) {
      expect(card(other).queryByRole('alert')).toBeNull();
    }
    expect(card('Needs you').queryByText('Nothing needs you now.')).toBeNull();
  });

  it('shows how far each active iteration is', async () => {
    new FakeFactory().dashboard();
    await openDashboard();

    expect(card('Active iterations').getByRole('link', { name: 'Iteration 3' })).toHaveAttribute(
      'href',
      '/projects/payments/iterations/3',
    );
    expect(card('Active iterations').getByRole('progressbar')).toHaveAccessibleName(/2 of 5 requirements delivered/);
  });
});

describe('open work by stage', () => {
  it('leads from each number to the list with the filter that finds the same', async () => {
    const stages = [
      { place: 'NOT_STARTED', stage: null, working: 1, waiting: 0, blocked: 2, paused: 3 },
      { place: 'STAGE', stage: 'implement', working: 4, waiting: 5, blocked: 6, paused: 7 },
      { place: 'DELIVERY', stage: null, working: 8, waiting: 0, blocked: 0, paused: 0 },
      { place: 'REVIEW', stage: null, working: 0, waiting: 9, blocked: 0, paused: 0 },
      { place: 'ELSEWHERE', stage: null, working: 10, waiting: 0, blocked: 0, paused: 0 },
    ];
    new FakeFactory().dashboard().on('GET /overview', () => answer(overview({ open: 55, stages })));
    await openDashboard();

    const links = card('Open work by stage').getAllByRole('link');
    expect(links.map((link) => [link.textContent, link.getAttribute('href')])).toEqual([
      ['1 being worked on: Not started', '/work-items?started=false&status=RECEIVED'],
      ['2 blocked: Not started', '/work-items?started=false&status=BLOCKED'],
      ['3 paused: Not started', '/work-items?started=false&status=PAUSED'],
      ['4 being worked on: implement', '/work-items?stage=implement&status=IN_PROGRESS'],
      ['5 waiting for a person: implement', '/work-items?stage=implement&status=AWAITING_APPROVAL'],
      ['6 blocked: implement', '/work-items?stage=implement&status=BLOCKED'],
      ['7 paused: implement', '/work-items?stage=implement&status=PAUSED'],
      ['8 being worked on: Opening the pull request', '/work-items?status=DELIVERING'],
      ['9 waiting for a person: Pull request in review', '/work-items?status=IN_REVIEW'],
    ]);
    // What only a newer server knows is shown, by its name.
    expect(card('Open work by stage').getByText('ELSEWHERE')).toBeVisible();
    expect(card('Open work by stage').getByText('10 being worked on')).toBeVisible();
  });

  it('opens a list that says and can undo that only what has not started is shown', async () => {
    new FakeFactory()
      .dashboard()
      .on('GET /work-items?started=false&status=RECEIVED', () => answer({ items: [], next: null }))
      .on('GET /work-items?status=RECEIVED', () => answer(example('work-items')));
    const page = await openDashboard();
    const user = userEvent.setup();

    await user.click(screen.getByRole('link', { name: '1 being worked on: Not started' }));
    expect(await screen.findByText('No work item matches these filters.')).toBeVisible();
    await user.click(screen.getByLabelText('Only what has not started'));
    expect(page.address()).toBe('/work-items?status=RECEIVED');
  });

  it('keeps several projects in the list, until one is chosen there', async () => {
    new FakeFactory()
      .on('GET /work-items?project=payments&project=default', () => answer(example('work-items')))
      .on('GET /work-items?project=default', () => answer(example('work-items')));
    const page = open('/work-items?project=payments&project=default');
    await screen.findByText('Add a health check');

    const choice = screen.getByLabelText('Project');
    expect(choice).toHaveDisplayValue('Project payments, Default project');
    await userEvent.setup().selectOptions(choice, 'default');
    expect(page.address()).toBe('/work-items?project=default');
  });
});

describe('the figures', () => {
  function figures(changes: Partial<DeliveryFigures>) {
    return new FakeFactory()
      .dashboard()
      .on('GET /delivery-figures?days=30', () => answer(example<DeliveryFigures>('delivery-figures', changes)));
  }

  it('say in words what they are, what they rest on, and whether they are better', async () => {
    new FakeFactory().dashboard();
    await openDashboard();

    const lead = card('Lead time');
    expect(lead.getByText('26 h')).toBeVisible();
    expect(lead.getByText('Better')).toBeVisible();
    expect(lead.getByText('4 h shorter than 30 h in the 30 days before')).toBeVisible();
    expect(lead.getByText(/^The median time from the intent/)).toHaveTextContent('includes the time that work waited');
    const accepted = card('Accepted without changes');
    expect(accepted.getByText('70 %')).toBeVisible();
    expect(accepted.getByText('Worse')).toBeVisible();
    expect(accepted.getByText('5 points lower than 75 % in the 30 days before')).toBeVisible();
    expect(accepted.getByText(/1 merged pull request is left out: it is not known/)).toBeVisible();
    expect(card('Delivery').getByText(/^Calculated for the time until/)).toHaveTextContent('15 Dec 2026');
  });

  it('call a lower bound so, and neither better nor worse', async () => {
    new FakeFactory().dashboard();
    await openDashboard();

    const cost = card('Cost per merged pull request');
    expect(cost.getByText(/at least/).parentElement).toHaveTextContent('at least $4.20');
    expect(cost.getByText(/^Not compared with the 30 days before: a model had no known price/)).toBeVisible();
    expect(cost.queryByText(/Better|Worse/)).toBeNull();
    expect(cost.getByText(/2 cancelled work items/)).toHaveTextContent('Not in it: 2 cancelled work items for $3.15');
  });

  it('say that a value is equal, and that a higher cost is worse', async () => {
    figures(example<DeliveryFigures>('delivery-figures.compared'));
    await openDashboard();

    expect(card('Lead time').getByText('The same')).toBeVisible();
    expect(card('Lead time').getByText('as in the 30 days before')).toBeVisible();
    expect(card('Accepted without changes').getByText('25 points higher than 50 % in the 30 days before')).toBeVisible();
    expect(card('Cost per merged pull request').getByText('Worse')).toBeVisible();
    expect(card('Cost per merged pull request').getByText('$0.50 more than $3.00 in the 30 days before')).toBeVisible();
  });

  it('say why there is nothing to compare with in the first period', async () => {
    figures(example<DeliveryFigures>('delivery-figures.first-period'));
    await openDashboard();

    expect(card('Lead time').getByRole('link')).toHaveTextContent('Based on 1 finished work item: Lead time');
    for (const name of ['Lead time', 'Accepted without changes', 'Cost per merged pull request']) {
      expect(card(name).getByText(/Nothing to compare with: the 30 days before have no data/)).toBeVisible();
      expect(card(name).queryByText(/Better|Worse|The same|left out/)).toBeNull();
    }
  });

  it('are never zero without data', async () => {
    const change = { previous: null, verdict: null, reason: 'NO_DATA' };
    figures({
      leadTime: { count: 0, medianSeconds: null, change },
      acceptance: { count: 0, accepted: 0, unknown: 0, notReviewed: 0, share: null, change },
      cost: {
        count: 0, averageUsd: null, complete: true, change,
        cameToNothing: { count: 0, cost: { usd: 0, complete: true } },
      },
    });
    await openDashboard();

    expect(card('Lead time').getByText('No work was finished in this time')).toBeVisible();
    expect(card('Accepted without changes').getByText('No pull request was counted in this time')).toBeVisible();
    expect(card('Cost per merged pull request').getByText('No pull request was merged in this time')).toBeVisible();
    for (const name of ['Lead time', 'Accepted without changes', 'Cost per merged pull request']) {
      expect(card(name).queryByRole('link')).toBeNull();
      expect(screen.getByRole('region', { name })).not.toHaveTextContent(/\b0\b/);
    }
  });

  it('keep the period and the projects in the address', async () => {
    const factory = new FakeFactory().dashboard();
    factory.on('GET /projects', () => answer(example('projects')));
    for (const search of ['days=7', 'days=7&project=default']) {
      factory.on(`GET /delivery-figures?${search}`, () => answer(example('delivery-figures')));
    }
    factory.on('GET /overview?project=default', () => answer(overview()));
    factory.on(`GET /work-items?${OPEN}&limit=5&project=default`, () => answer(example('work-items')));
    const user = userEvent.setup();
    const page = await openDashboard();

    await user.selectOptions(screen.getByLabelText('Period'), '7');
    expect(page.address()).toBe('/?days=7');
    await user.click(screen.getByLabelText('Default project'));
    expect(page.address()).toBe('/?days=7&project=default');
    await waitFor(() => {
      expect(factory.count('GET /delivery-figures?days=7&project=default')).toBe(1);
      expect(factory.count('GET /overview?project=default')).toBe(1);
    });
    await user.click(screen.getByLabelText('Default project'));
    expect(page.address()).toBe('/?days=7');
  });

  it('open from the address of a colleague who sees more projects', async () => {
    const factory = new FakeFactory().dashboard();
    const shared = 'project=default&project=secret';
    factory.on(`GET /delivery-figures?days=14&${shared}`, () => answer(example('delivery-figures', { days: 14 })));
    factory.on(`GET /overview?${shared}`, () => answer(overview()));
    factory.on(`GET /work-items?${OPEN}&limit=5&${shared}`, () => answer(example('work-items')));
    const page = await openDashboard(`/?days=14&${shared}`);

    expect(screen.getByLabelText('Period')).toHaveValue('14');
    expect(card('Lead time').getByText('26 h')).toBeVisible();
    expect(screen.queryByRole('alert')).toBeNull();
    expect(page.address()).toBe(`/?days=14&${shared}`);
    // What needs the reader is that of all their projects, whatever is chosen.
    expect(factory.count('GET /overview')).toBeGreaterThan(0);
  });

  it('are asked for once, and again only on request', async () => {
    vi.useFakeTimers();
    const factory = new FakeFactory().dashboard();
    open('/');
    await pass(100);
    await pass(60_000);
    expect(factory.count('GET /overview')).toBeGreaterThan(10);
    expect(factory.count('GET /delivery-figures?days=30')).toBe(1);

    screen.getByRole('button', { name: 'Calculate again' }).click();
    await pass(100);
    expect(factory.count('GET /delivery-figures?days=30')).toBe(2);
  });
});

describe('the list behind a figure', () => {
  const PERIOD = 'days=30&until=2026-12-15T09%3A10%3A00Z';

  it.each([
    ['lead-time', 'Lead time', '26 h', '30 min'],
    ['acceptance', 'Accepted without changes', 'Not accepted without changes', 'Accepted without changes'],
    ['cost', 'Cost per merged pull request', 'at least $6.50', '$1.90'],
  ])('shows what each work item adds to %s', async (figure, name, first, second) => {
    new FakeFactory()
      .dashboard()
      .on(`GET /delivery-figures/work-items?figure=${figure}&${PERIOD}`, () => answer(example(`figure-work.${figure}`)));
    const page = await openDashboard();

    await userEvent.setup().click(card(name).getByRole('link'));

    expect(await screen.findByRole('heading', { level: 1, name })).toHaveFocus();
    expect(page.address()).toBe(`/figures?figure=${figure}&${PERIOD}`);
    const link = await screen.findByRole('link', { name: 'Validate the IBAN checksum in the payment form' });
    expect(link).toHaveAttribute('href', `/work-items/${WORK_ITEM}`);
    expect(link.closest('li')).toHaveTextContent(first);
    expect(screen.getByRole('link', { name: 'Add a health check' }).closest('li')).toHaveTextContent(second);
    expect(screen.getByText(/2 work items from/)).toBeVisible();
    await expectAccessible(page.container);
  });

  it('says each reason, and shows a title as it is', async () => {
    const work = example<FigureWork>('figure-work.acceptance');
    const items = work.items.slice(0, 1).map((item) => ({
      ...item,
      title: '<img src=x onerror=alert(1)> **bold**',
      reasons: ['CLOSED', 'GATE', 'REVIEW', 'COMMITS', 'NEWER'],
      pullRequest: 'javascript:alert(1)',
    }));
    new FakeFactory().on('GET /delivery-figures/work-items?figure=acceptance&days=30', () => answer({ ...work, items }));
    const page = open('/figures?figure=acceptance');

    expect(await screen.findByRole('link', { name: '<img src=x onerror=alert(1)> **bold**' })).toBeVisible();
    expect(page.container.querySelector('img[src="x"]')).toBeNull();
    expect(screen.queryByRole('link', { name: 'Pull request' })).toBeNull();
    const reasons = screen.getByRole('list', { name: 'Why it was not accepted without changes' });
    expect(within(reasons).getAllByRole('listitem').map((reason) => reason.textContent)).toEqual([
      'Closed without a merge',
      'Changes were requested at an approval',
      'A review requested changes',
      'People committed to the branch',
      'NEWER',
    ]);
  });

  it('says why the factory refuses an address', async () => {
    new FakeFactory().on('GET /delivery-figures/work-items?figure=speed&days=30', () => refusal(400, 'figure: must be one of'));
    open('/figures?figure=speed');

    expect(await screen.findByRole('alert')).toHaveTextContent('figure: must be one of');
    expect(screen.getByRole('heading', { level: 1, name: 'Behind a figure' })).toBeVisible();
  });
});
