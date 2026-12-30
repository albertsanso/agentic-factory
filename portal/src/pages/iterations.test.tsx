import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Backlog, Impact, Iteration, Iterations, Session } from '../api/types';
import { answer, DIGEST, example, expectAccessible, FakeFactory, open, refusal, WORK_ITEM } from '../test/factory';

const AUDITOR = { name: 'adam', role: 'auditor', approves: [] } satisfies Session;
const API = '/projects/payments/iterations';
const PAGE = `${API}/14`;

function factoryOf(iteration: string, changes: Partial<Iteration> = {}, session?: Session): FakeFactory {
  const factory = new FakeFactory(session);
  factory.on('GET /projects/payments', () => answer(example('project')));
  factory.on('GET /projects/payments/requirements', () => answer(example<Backlog>('requirements')));
  factory.on(`GET ${API}`, () => answer(example('iterations')));
  factory.on(`GET ${PAGE}`, () => answer(example<Iteration>(`iteration.${iteration}`, changes)));
  return factory;
}

function region(name: string | RegExp) {
  return within(screen.getByRole('region', { name }));
}

/** Asks again for what is shown, as the next poll does. */
async function reload(page: ReturnType<typeof open>) {
  await page.client.invalidateQueries();
}

describe('the iterations of a project', () => {
  it('lists them, and plans the next one with the keyboard', async () => {
    const factory = factoryOf('planned');
    factory.on(`GET ${API}`, () => answer(example<Iterations>('iterations', { plannable: true })));
    factory.on(`POST ${API}`, () => answer(example('iteration.planned'), 201));
    const user = userEvent.setup();
    const page = open(API);
    expect(await screen.findByRole('link', { name: 'Iteration 13' })).toHaveAttribute('href', `${API}/13`);
    expect(region('All iterations').getAllByRole('listitem')[0]).toHaveTextContent('Being planned');
    await expectAccessible(page.container);
    await user.click(screen.getByLabelText('Goal'));
    await user.keyboard('Faster invoices{Enter}');
    await waitFor(() => {
      expect(page.address()).toBe(PAGE);
    });
    expect(factory.sent(`POST ${API}`)[0]?.body).toEqual({ goal: 'Faster invoices' });
  });

  it('says why a project has none', async () => {
    factoryOf('planned').on(`GET ${API}`, () => answer(example('iterations.continuous')));
    const { container } = open(API);
    expect(await screen.findByText(/works in continuous flow/)).toBeVisible();
    expect(screen.queryByLabelText('Goal')).toBeNull();
    await expectAccessible(container);
  });
});

describe('planning', () => {
  it('shows scope, backlog, capacity and the reasons of the agent', async () => {
    factoryOf('planned');
    const { container } = open(PAGE);
    expect(await screen.findByText('Invoices are right and arrive on the same day')).toBeVisible();
    const scope = region('Scope').getAllByRole('listitem');
    expect(scope[0]).toHaveTextContent('Carried over');
    expect(scope[0]).toHaveTextContent('1 work item to do · open: AC-2');
    expect(region('Scope').getByText(/Taken out: 119 by ann/)).toBeVisible();
    // Neither the epic, nor what is delivered or in the scope.
    const backlog = await region('Backlog').findAllByRole('button');
    expect(backlog.map((button) => button.textContent)).toEqual(['Add 121']);
    expect(region('Use of the capacity').getByText('9 hours of 60 hours', { exact: false })).toHaveTextContent('fits');
    expect(region('Use of the capacity').getByText(/Blue fits, red is too much/)).toBeVisible();
    const proposal = region('Proposal of an agent');
    expect(proposal.getByText('It depends on requirement 121, which is not ready.')).toBeVisible();
    expect(proposal.getByText('There is too little review time left for it.')).toBeVisible();
    expect(proposal.getAllByText('In the words of the agent “iteration-planner”')).toHaveLength(2);
    expect(screen.getByText(/opens no pull requests for billing/)).toBeVisible();
    await expectAccessible(container);
  });

  it('adds and removes with the revision and the rest of the plan', async () => {
    const factory = factoryOf('planned');
    factory.on(`PUT ${PAGE}`, () => refusal(409, 'Somebody else changed the iteration in the meantime. Read it again'));
    const user = userEvent.setup();
    open(PAGE);
    await user.click(await screen.findByRole('button', { name: 'Add 121' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Somebody else changed the iteration');
    await user.click(screen.getByRole('button', { name: 'Take 118 out' }));
    await waitFor(() => {
      expect(factory.count(`PUT ${PAGE}`)).toBe(2);
    });
    const { goal, weeks, capacity } = example<Iteration>('iteration.planned');
    const [added, removed] = factory.sent(`PUT ${PAGE}`).map(({ body }) => body);
    const kept = { requirement: 122, version: 1 };
    expect(added).toEqual({
      revision: 6,
      goal,
      weeks,
      capacity,
      commitments: [kept, { requirement: 118, version: 3 }, { requirement: 121, version: 1 }],
    });
    expect(removed).toMatchObject({ commitments: [kept] });
  });

  it('changes goal and capacity, and keeps what is typed when the scope changes', async () => {
    let revision = 6;
    const factory = factoryOf('planned');
    factory.on(`GET ${PAGE}`, () => answer(example<Iteration>('iteration.planned', { revision })));
    factory.on(`PUT ${PAGE}`, () => answer(example('iteration.planned')));
    const user = userEvent.setup();
    const page = open(PAGE);
    const reviewTime = await screen.findByLabelText('Review time in hours');
    await user.clear(reviewTime);
    await user.type(reviewTime, 'many');
    await user.click(screen.getByRole('button', { name: 'Save goal and capacity' }));
    expect(reviewTime).toHaveFocus();
    expect(factory.count(`PUT ${PAGE}`)).toBe(0);
    await user.clear(reviewTime);
    await user.type(reviewTime, '20.5');
    revision = 7;
    await reload(page);
    expect(reviewTime).toHaveValue('20.5');
    await user.click(screen.getByRole('button', { name: 'Save goal and capacity' }));
    expect(factory.sent(`PUT ${PAGE}`)[0]?.body).toMatchObject({ revision: 7, capacity: { reviewHours: 20.5 } });
  });

  it('names what does not fit, and does not offer to submit it', async () => {
    factoryOf('exceeded');
    const { container } = open(PAGE);
    expect(await screen.findByText(/The scope does not fit the capacity/)).toHaveTextContent(
      'Review time: 12 hours too much. Agent budget: $160.00 too much. It cannot be submitted or started until it fits.',
    );
    expect(region('Use of the capacity').getAllByText(/too much$/)).toHaveLength(2);
    expect(screen.queryByRole('button', { name: /Submit|Start/ })).toBeNull();
    await expectAccessible(container);
  });

  it('submits what was read, and starts', async () => {
    const factory = factoryOf('planned', { actions: ['CHANGE', 'SUBMIT', 'START'] });
    factory.on(`POST ${PAGE}/submit`, () => answer(example('iteration.submitted')));
    factory.on(`POST ${PAGE}/start`, () => refusal(409, 'Iteration 13 must be closed first'));
    const user = userEvent.setup();
    open(PAGE);
    await user.click(await screen.findByRole('button', { name: 'Submit the scope for approval' }));
    expect(factory.sent(`POST ${PAGE}/submit`)[0]?.body).toEqual({ revision: 6 });
    await user.click(await screen.findByRole('button', { name: 'Start the iteration' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Iteration 13 must be closed first');
  });

  it('shows an auditor everything without any action', async () => {
    factoryOf('planned', { actions: [] }, AUDITOR);
    const { container } = open(PAGE);
    expect(await screen.findByRole('region', { name: 'Scope' })).toBeVisible();
    expect(region('Proposal of an agent').getByText('Left out')).toBeVisible();
    expect(within(screen.getByRole('main')).queryByRole('button')).toBeNull();
    expect(screen.queryByRole('region', { name: 'Backlog' })).toBeNull();
    await expectAccessible(container);
  });

  it('knows no iteration that is not there', async () => {
    factoryOf('planned').on(`GET ${API}/99`, () => refusal(404, 'There is no iteration 99'));
    open(`${API}/99`);
    expect(await screen.findByRole('heading', { name: 'There is no such iteration' })).toBeVisible();
  });
});

describe('a proposal', () => {
  const running = { ...(example<Iteration>('iteration.planned').proposal as object), status: 'RUNNING' };

  it('leaves the page usable while an agent plans, and then shows the result', async () => {
    const proposal = { ...running, served: [], deferred: [] } as unknown as Iteration['proposal'];
    let changes: Partial<Iteration> = { proposal, actions: ['CHANGE', 'SUBMIT'] };
    const factory = factoryOf('planned');
    factory.on(`GET ${PAGE}`, () => answer(example<Iteration>('iteration.planned', changes)));
    const page = open(PAGE);
    expect(await screen.findByText('An agent plans')).toBeVisible();
    expect(screen.queryByRole('button', { name: /proposal/ })).toBeNull();
    expect(await screen.findByRole('button', { name: 'Add 121' })).toBeEnabled();
    await expectAccessible(page.container);
    changes = {};
    await reload(page);
    expect(await screen.findByText('Customers get their invoice sooner.')).toBeVisible();
    expect(screen.queryByText('An agent plans')).toBeNull();
  });

  it('says why it failed, and is asked for once more', async () => {
    const proposal = {
      ...running,
      status: 'FAILED',
      reason: 'The agent named requirement 999, which it was not given',
      served: [],
      deferred: [],
    } as unknown as Iteration['proposal'];
    const factory = factoryOf('planned', { proposal });
    factory.on(`POST ${PAGE}/proposals`, () => answer(example('iteration.planned')));
    const user = userEvent.setup();
    open(PAGE);
    expect(await screen.findByText(/The scope stayed as it was/)).toHaveTextContent('named requirement 999');
    await user.click(screen.getByRole('button', { name: 'Ask for another proposal' }));
    expect(factory.count(`POST ${PAGE}/proposals`)).toBe(1);
  });

  it('needs a goal', async () => {
    factoryOf('planned', { goal: '', proposal: null, actions: ['CHANGE'] });
    open(PAGE);
    expect(await screen.findByText(/once the iteration has a goal/)).toBeVisible();
    expect(screen.queryByRole('button', { name: 'Ask for a proposal' })).toBeNull();
  });
});

describe('approving a scope', () => {
  it('sends the digest that was shown', async () => {
    const factory = factoryOf('submitted');
    factory.on(`POST ${PAGE}/approve`, () => answer(example('iteration.submitted')));
    const user = userEvent.setup();
    const { container } = open(PAGE);
    const card = within(await screen.findByRole('region', { name: 'Approval of the scope' }));
    expect(card.getByText(/Approved by bob as sponsor/)).toHaveTextContent('Go on');
    expect(card.getByText(/last approval that is missing/)).toBeVisible();
    await expectAccessible(container);
    await user.click(card.getByRole('button', { name: 'Approve the scope as product-owner' }));
    expect(factory.sent(`POST ${PAGE}/approve`)[0]?.body).toEqual({ role: 'product-owner', digest: DIGEST });
  });

  it('asks for the password where the scope must be signed', async () => {
    const submitted = example<Iteration>('iteration.submitted');
    const factory = factoryOf('submitted');
    factory.on(`GET ${PAGE}`, () =>
      answer({ ...submitted, approval: { ...submitted.approval, needsSignature: true } }),
    );
    factory.on('POST /signatures', () => answer({ signature: 'asfc_once' }));
    factory.on(`POST ${PAGE}/approve`, () => answer(submitted));
    const user = userEvent.setup();
    const { container } = open(PAGE);
    const button = await screen.findByRole('button', { name: 'Sign and approve the scope as product-owner' });
    expect(screen.getByText(/You sign: “I approve this scope as product-owner”/)).toBeVisible();
    await expectAccessible(container);

    await user.type(screen.getByLabelText('Your password'), 'correct horse');
    await user.click(button);

    await waitFor(() => expect(factory.count(`POST ${PAGE}/approve`)).toBe(1));
    expect(factory.sent('POST /signatures')[0]?.body).toMatchObject({ digest: DIGEST });
    expect(factory.sent(`POST ${PAGE}/approve`)[0]?.body).toEqual({
      role: 'product-owner',
      digest: DIGEST,
      signature: 'asfc_once',
    });
  });

  it('refuses only with a comment', async () => {
    const factory = factoryOf('submitted');
    factory.on(`POST ${PAGE}/refuse`, () => answer(example('iteration.planned')));
    const user = userEvent.setup();
    open(PAGE);
    const refuse = await screen.findByRole('button', { name: 'Refuse the scope as product-owner' });
    await user.click(refuse);
    expect(screen.getByLabelText('Comment')).toHaveFocus();
    expect(factory.count(`POST ${PAGE}/refuse`)).toBe(0);
    await user.keyboard('Too much');
    await user.click(refuse);
    expect(factory.sent(`POST ${PAGE}/refuse`)[0]?.body).toEqual({
      role: 'product-owner',
      digest: DIGEST,
      comment: 'Too much',
    });
  });

  it('is not sent for a scope that changed while it was read', async () => {
    const submitted = example<Iteration>('iteration.submitted');
    let now = submitted;
    const factory = factoryOf('submitted');
    factory.on(`GET ${PAGE}`, () => answer(now));
    factory.on(`POST ${PAGE}/approve`, () => {
      now = {
        ...submitted,
        commitments: submitted.commitments.slice(1),
        approval: { ...submitted.approval, digest: 'another' },
      };
      return refusal(409, 'The scope is another one by now');
    });
    const user = userEvent.setup();
    const { container } = open(PAGE);
    await user.click(await screen.findByRole('button', { name: /Approve the scope/ }));
    expect(await screen.findByText(/The scope changed while you were reading it/)).toBeVisible();
    expect(screen.getByText(/The scope is another one by now/)).toBeVisible();
    expect(region('Scope').queryByText(/Send an invoice/)).toBeNull();
    expect(screen.queryByRole('button', { name: /Approve/ })).toBeNull();
    await expectAccessible(container);
    await user.click(screen.getByRole('button', { name: 'I have looked at the new scope' }));
    await user.click(screen.getByRole('button', { name: /Approve the scope/ }));
    expect(factory.sent(`POST ${PAGE}/approve`)[1]?.body).toMatchObject({ digest: 'another' });
  });

  it('is not asked to look again after changing and submitting it', async () => {
    const planned = example<Iteration>('iteration.planned');
    const submitted = example<Iteration>('iteration.submitted');
    let now = { ...planned, approval: { ...planned.approval, digest: 'earlier' } };
    const factory = factoryOf('planned');
    factory.on(`GET ${PAGE}`, () => answer(now));
    const page = open(PAGE);
    await screen.findByRole('region', { name: 'Approval of the scope' });
    now = submitted;
    await reload(page);
    expect(await screen.findByRole('button', { name: 'Approve the scope as product-owner' })).toBeVisible();
  });

  it('says why somebody may not', async () => {
    const { approval } = example<Iteration>('iteration.submitted');
    const reason = 'It needs somebody who approves as product-owner in this project';
    factoryOf('submitted', { approval: { ...approval, decidable: [], reason } });
    open(PAGE);
    expect(await screen.findByText(`${reason}.`)).toBeVisible();
    expect(screen.queryByRole('button', { name: /Approve|Refuse/ })).toBeNull();
  });

  it('is listed and counted with the other decisions', async () => {
    factoryOf('submitted').on('GET /scope-approvals', () => answer(example('scope-approvals')));
    const { container } = open('/approvals');
    expect(await screen.findByRole('link', { name: 'Scope of iteration 14' })).toHaveAttribute('href', PAGE);
    expect(screen.getByRole('link', { name: 'Change 1 of iteration 14' })).toBeVisible();
    const gates = example<unknown[]>('gates').length;
    expect(screen.getByRole('link', { name: `Approvals, ${String(gates + 2)} wait for you` })).toBeVisible();
    await expectAccessible(container);
  });
});

describe('changing the scope of an active iteration', () => {
  it('asks about each work item that is affected before the change can be submitted', async () => {
    const factory = factoryOf('active');
    factory.on(`POST ${PAGE}/impact`, ({ body }) =>
      answer(example<Impact>((body as { work: unknown[] }).work.length === 0 ? 'impact' : 'impact.decided')),
    );
    factory.on(`POST ${PAGE}/changes`, () => answer(example('iteration.active')));
    const user = userEvent.setup();
    const { container } = open(PAGE);
    expect(await screen.findByText('Version 4 waits in the backlog. Version 3 applies here.')).toBeVisible();
    await user.click(screen.getByRole('button', { name: 'See what changes with version 4 of 118' }));
    const card = within(await screen.findByRole('region', { name: 'Requirement 118: version 4 instead of 3' }));
    expect(await card.findByText(/It does not fit the capacity/)).toHaveTextContent('Review time: 3 hours too much');
    expect(card.getByText('Before: A total of 1.005 is shown as 1.01')).toBeVisible();
    expect(card.getByText(/It replaces change 1/)).toBeVisible();
    const submit = card.getByRole('button', { name: 'Submit the change' });
    expect(submit).toBeDisabled();
    await expectAccessible(container);
    await user.click(card.getByRole('radio', { name: /^Cancel it/ }));
    await waitFor(() => {
      expect(submit).toBeEnabled();
    });
    await user.click(submit);
    expect(factory.sent(`POST ${PAGE}/changes`)[0]?.body).toEqual({
      requirement: 118,
      version: 4,
      work: [{ workItem: WORK_ITEM, cancel: true }],
      digest: 'd2',
    });
    await waitFor(() => {
      expect(screen.queryByRole('button', { name: 'Submit the change' })).toBeNull();
    });
  });

  it('shows the effect of one that waits, and that the old version applies until then', async () => {
    const factory = factoryOf('active');
    factory.on(`POST ${PAGE}/changes/1/approve`, () => refusal(409, 'Work that it affects has moved on'));
    const user = userEvent.setup();
    const { container } = open(PAGE);
    const card = within(
      await screen.findByRole('region', { name: 'Change 1: Requirement 118: version 4 instead of 3' }),
    );
    expect(card.getByText(/Until it is approved, version 3 applies/)).toBeVisible();
    expect(card.getByText(/It is cancelled, and an open pull request of it is closed/)).toBeVisible();
    expect(region('Decided changes').getByText(/Refused by paula/)).toHaveTextContent('Not in this iteration');
    await expectAccessible(container);
    await user.click(card.getByRole('button', { name: 'Approve the change as product-owner' }));
    expect(factory.sent(`POST ${PAGE}/changes/1/approve`)[0]?.body).toEqual({ role: 'product-owner', digest: 'd2' });
    expect(await card.findByRole('alert')).toHaveTextContent('has moved on');
  });

  it('lets one that no longer fits only be refused', async () => {
    const { changes } = example<Iteration>('iteration.active');
    const problem = 'Work that it affects has moved on since it was submitted: submit it once more';
    factoryOf('active', { changes: changes.slice(0, 1).map((change) => ({ ...change, problem })) });
    open(PAGE);
    expect(await screen.findByText(/It cannot be approved/)).toHaveTextContent('has moved on');
    expect(screen.queryByRole('button', { name: /Approve/ })).toBeNull();
    expect(screen.getByRole('button', { name: 'Refuse the change as product-owner' })).toBeVisible();
  });

  it('takes out and adds by a change too', async () => {
    const factory = factoryOf('active');
    factory.on(`POST ${PAGE}/impact`, () => answer(example('impact')));
    const user = userEvent.setup();
    open(PAGE);
    await user.click(await screen.findByRole('button', { name: 'Take 122 out' }));
    expect(await screen.findByRole('region', { name: 'Take requirement 122 out' })).toBeVisible();
    await user.click(await screen.findByRole('button', { name: 'Add 121' }));
    expect(await screen.findByRole('region', { name: 'Add requirement 121 in version 1' })).toBeVisible();
    expect(factory.sent(`POST ${PAGE}/impact`).map(({ body }) => body)).toEqual([
      { requirement: 122, version: null, work: [] },
      { requirement: 121, version: 1, work: [] },
    ]);
    expect(factory.count(`PUT ${PAGE}`)).toBe(0);
  });
});

describe('the end of an iteration', () => {
  it('names the work and the pull request that a decision ends, before it is sent', async () => {
    const factory = factoryOf('in-review');
    factory.on(`POST ${PAGE}/close`, () => answer(example('iteration.closed')));
    const user = userEvent.setup();
    const { container } = open(PAGE);
    const card = within(await screen.findByRole('region', { name: 'Close the iteration' }));
    const mail = within(card.getByRole('group', { name: '122: Send an invoice by mail' }));
    expect(mail.getByRole('listitem')).toHaveTextContent('Send an invoice by mail, and its pull request will be closed');
    expect(mail.getByRole('link', { name: 'its pull request' })).toHaveAttribute(
      'href',
      'https://github.com/acme/billing/pull/61',
    );
    await user.click(mail.getByRole('radio', { name: 'Return it to the backlog' }));
    expect(card.getByText(/Closing cancels 1 work item and closes 1 pull request/)).toBeVisible();
    await user.click(card.getByRole('button', { name: 'Close the iteration' }));
    expect(card.getByText('Decide about requirement 118.')).toBeVisible();
    expect(factory.count(`POST ${PAGE}/close`)).toBe(0);
    await expectAccessible(container);
    await user.keyboard(' ');
    await user.click(card.getByRole('button', { name: 'Close the iteration' }));
    expect(factory.sent(`POST ${PAGE}/close`)[0]?.body).toEqual({
      decisions: [
        { requirement: 122, decision: 'return' },
        { requirement: 118, decision: 'carry-over' },
      ],
    });
  });

  it('shows the report of a closed one, with what it does not know', async () => {
    factoryOf('closed');
    const { container } = open(PAGE);
    const report = within(await screen.findByRole('region', { name: 'Report' }));
    expect(report.getByText('5 of 8')).toBeVisible();
    expect(report.getByText('5, which waited 25 hours in all')).toBeVisible();
    expect(report.getByText(/is not how long somebody reviewed/)).toBeVisible();
    expect(report.getAllByText('(incomplete: a model had no known price)')).toHaveLength(2);
    expect(report.getByText(/Returned to the backlog/)).toBeVisible();
    expect(report.getByText(/Customers pay twice/)).toHaveTextContent('Asked for by bob');
    expect(within(screen.getByRole('main')).queryByRole('button')).toBeNull();
    await expectAccessible(container);
  });

  it('is ended early by a person who confirms it', async () => {
    const factory = factoryOf('active');
    factory.on(`POST ${PAGE}/end`, () => answer(example('iteration.in-review')));
    const user = userEvent.setup();
    open(PAGE);
    await user.click(await screen.findByRole('button', { name: 'End it now' }));
    expect(factory.count(`POST ${PAGE}/end`)).toBe(0);
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'End the iteration' }));
    await waitFor(() => {
      expect(screen.queryByRole('dialog')).toBeNull();
    });
    expect(factory.count(`POST ${PAGE}/end`)).toBe(1);
  });
});
