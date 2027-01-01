import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { Budget, PullRequest, Session, Specification, Task, Usage, Verification, WorkItem, WorkItemPage } from '../api/types';
import {
  answer, changeAnswer, example, expectAccessible, FakeFactory, open, pass, refusal, WORK_ITEM,
} from '../test/factory';

const PAGE = `/work-items/${WORK_ITEM}`;

/** Opens the page of a work item and waits until nothing is loading any more. */
async function openWorkItem() {
  const page = open(PAGE);
  await screen.findByRole('heading', { level: 1, name: /IBAN|Review/ });
  await waitFor(() => {
    expect(screen.queryByText('Loading…')).toBeNull();
  });
  return page;
}

function card(name: string | RegExp) {
  return within(screen.getByRole('region', { name }));
}

describe('the list', () => {
  it('shows why work is blocked, and what is not known yet', async () => {
    new FakeFactory().on('GET /work-items', () => answer(example('work-items')));
    open('/work-items');

    await screen.findByText('Add a health check');
    const [blocked, received] = card(/newest first/).getAllByRole('listitem');
    expect(blocked).toHaveTextContent('Which country codes are allowed?');
    expect(blocked).toHaveTextContent('Blocked');
    expect(blocked).toHaveTextContent('Tier 2');
    expect(blocked).toHaveTextContent('at least $1.23');
    expect(blocked).toHaveTextContent('incomplete');
    expect(received).toHaveTextContent('Tier not assessed');
    expect(received).toHaveTextContent('No cost yet');
    expect(received).not.toHaveTextContent('$');
    expect(screen.getByRole('navigation', { name: 'Pages' })).toBeVisible();
  });

  it('keeps the filters and the page in the address', async () => {
    const factory = new FakeFactory();
    const next = example<WorkItemPage>('work-items').next ?? '';
    factory.on('GET /work-items', () => answer(example('work-items')));
    factory.on('GET /work-items?status=BLOCKED', () => answer(example('work-items')));
    factory.on('GET /work-items?status=BLOCKED&status=PAUSED', () => answer(example('work-items')));
    const last = `/work-items?status=BLOCKED&status=PAUSED&before=${next}`;
    factory.on(`GET ${last}`, () => answer({ items: [], next: null }));
    const user = userEvent.setup();
    const page = open('/work-items');
    await screen.findByText('Add a health check');

    await user.click(screen.getByLabelText('Blocked'));
    await user.click(screen.getByLabelText('Paused'));
    await user.click(await screen.findByRole('link', { name: 'Older' }));
    expect(await screen.findByText('No work item matches these filters.')).toBeVisible();
    expect(page.address()).toBe(last);
    page.unmount();

    // A reload, or a colleague who got the link.
    open(last);
    expect(await screen.findByText('No work item matches these filters.')).toBeVisible();
    expect(screen.getByLabelText('Blocked')).toBeChecked();
    expect(screen.getByLabelText('Paused')).toBeChecked();
    expect(screen.queryByRole('link', { name: 'Older' })).toBeNull();
    expect(screen.getByRole('link', { name: 'Newest' })).toHaveAttribute('href', '/work-items?status=BLOCKED&status=PAUSED');
  });

  it('has no landmark for further pages when there are none', async () => {
    new FakeFactory().on('GET /work-items', () => answer({ ...example<WorkItemPage>('work-items'), next: null }));
    open('/work-items');
    await screen.findByText('Add a health check');
    expect(screen.queryByRole('navigation', { name: 'Pages' })).toBeNull();
  });

  it('starts at the newest again with another filter', async () => {
    const factory = new FakeFactory();
    factory.on('GET /work-items?before=x', () => answer(example('work-items')));
    factory.on('GET /work-items?repository=billing', () => answer({ items: [], next: null }));
    factory.on('GET /work-items?repository=billing&stage=test', () => answer({ items: [], next: null }));
    const user = userEvent.setup();
    const page = open('/work-items?before=x');
    await screen.findByText('Add a health check');

    await user.selectOptions(screen.getByLabelText('Repository'), await screen.findByRole('option', { name: 'billing' }));
    expect(page.address()).toBe('/work-items?repository=billing');
    await user.type(screen.getByLabelText('Stage'), 'test{Enter}');
    expect(page.address()).toBe('/work-items?repository=billing&stage=test');
  });
});

describe('the page of a work item', () => {
  it('shows running work: stages, runs, cost, checks and reports', async () => {
    new FakeFactory().workItem('running');
    const { container } = await openWorkItem();

    const stages = within(screen.getByRole('region', { name: 'Stages' })).getAllByRole('listitem');
    expect(stages.map((stage) => stage.textContent.replace(/\s+/g, ' ').trim())).toEqual([
      'implement done',
      'test current, in progress',
      'review upcoming',
      'security upcomingthen approval by code-owner from tier 2, security from tier 3',
    ]);
    expect(stages[1]).toHaveAttribute('aria-current', 'step');
    expect(card('Runs').getByText('Running')).toBeVisible();
    expect(card('Runs').getByText(/2 attempts/)).toBeVisible();
    expect(card('Budget').getByText(/at least \$1\.23/)).toHaveTextContent('incomplete');
    expect(card('Reports of the agents').getByText('In the words of the agent “tester”')).toBeVisible();
    expect(card('Checks of the factory').getByText('Not met')).toBeVisible();
    expect(card('Checks of the factory').getByText('Accepted by sam')).toBeVisible();
    // Implement is done, but nobody checked it.
    expect(card('Checks of the factory').getByText(/this stage has no exit criteria/)).toBeVisible();
    expect(card('From the intent to the result').queryByText(/Merge outstanding/)).toBeNull();
    expect(screen.queryByRole('region', { name: /^Blocked/ })).toBeNull();
    await expectAccessible(container);
  });

  it('does not show a stage without exit criteria as passed', async () => {
    const factory = new FakeFactory().workItem('done');
    factory.on(`GET ${PAGE}/verifications`, () => answer([]));
    await openWorkItem();

    expect(card('Checks of the factory').getAllByText(/Nothing was checked/)).toHaveLength(4);
    expect(card('Checks of the factory').queryByText('Passed')).toBeNull();
    expect(card('From the intent to the result').getByText('nothing was checked')).toBeVisible();
  });

  it('shows returned work at its first stage again, with the rounds', async () => {
    new FakeFactory().workItem('returned');
    await openWorkItem();
    const stages = within(screen.getByRole('region', { name: 'Stages' }));
    expect(stages.getAllByRole('listitem')[0]).toHaveTextContent('current');
    expect(stages.getAllByRole('listitem')[1]).toHaveTextContent('upcoming');
    expect(stages.getByText(/Sent back 2 times/)).toBeVisible();
    // What the stage "test" said is about the change before.
    expect(card('Checks of the factory').getByText(/From an earlier round/)).toBeVisible();
    expect(card('Reports of the agents').getAllByText(/From an earlier round/)).toHaveLength(1);
    expect(card('From the intent to the result').getByText('nothing was checked')).toBeVisible();
  });

  it('shows the issue that asked for the work, with a link, and the text that was taken', async () => {
    new FakeFactory().workItem('running');
    const { container } = await openWorkItem();

    const asked = card('What was asked for');
    expect(asked.getByRole('link', { name: 'issue #42' })).toHaveAttribute(
      'href',
      'https://github.com/acme/my-service/issues/42',
    );
    expect(asked.getByText(/IBAN/)).toBeVisible();
    await expectAccessible(container);
  });

  it('mentions no issue for work that none asked for', async () => {
    new FakeFactory().workItem('blocked');
    await openWorkItem();

    expect(card('What was asked for').queryByText(/issue/i)).toBeNull();
  });

  it('shows the reason of a block and the actions first', async () => {
    new FakeFactory().workItem('blocked');
    const { container } = await openWorkItem();
    expect(screen.getAllByRole('region')[0]).toHaveAccessibleName('Blocked at the stage “implement”');
    expect(card(/^Blocked/).getByText(/Which country codes are allowed/)).toBeVisible();
    expect(card(/^Blocked/).getByRole('button', { name: 'Answer and continue' })).toBeVisible();
    expect(card(/^Blocked/).getByRole('button', { name: 'Retry without an answer' })).toBeVisible();
    await expectAccessible(container);
  });

  it('shows questions and answers after the work went on, and the open approval', async () => {
    const factory = new FakeFactory().workItem('awaiting-approval');
    factory.on(`GET ${PAGE}/gates`, () => answer([example('gate.half-approved')]));
    await openWorkItem();
    expect(card('Questions and answers').getByText(/Which country codes/)).toBeVisible();
    expect(card('Questions and answers').getByText('All of SEPA')).toBeVisible();
    expect(card('Approvals').getByText(/still needs security/)).toBeVisible();
    expect(card('Approvals').getByText('olga')).toBeVisible();
  });

  it('shows the open pull request, and its merge as outstanding', async () => {
    const factory = new FakeFactory().workItem('in-review');
    factory.on(`GET ${PAGE}/pull-request`, () => answer(example('pull-request.open')));
    await openWorkItem();
    const chain = card('From the intent to the result');
    expect(chain.getByRole('link', { name: 'Pull request #12' })).toHaveAttribute('href', 'https://github.com/acme/my-service/pull/12');
    expect(chain.getByText(/Merge outstanding/)).toBeVisible();
  });

  it('shows the merge of done work, and nothing outstanding without a pull request', async () => {
    const factory = new FakeFactory().workItem('done');
    factory.on(`GET ${PAGE}/pull-request`, () => answer(example('pull-request.merged')));
    const { unmount } = await openWorkItem();
    expect(card('From the intent to the result').getByText(/fedcba98/)).toBeVisible();
    unmount();

    new FakeFactory().workItem('done');
    await openWorkItem();
    const chain = card('From the intent to the result');
    expect(chain.queryByText(/Merge|Pull request/)).toBeNull();
    expect(chain.getByRole('link', { name: 'Download the change' })).toHaveAttribute('href', `${PAGE}/changes`);
  });

  it('shows cancelled work where it stopped, without an action', async () => {
    new FakeFactory().workItem('cancelled');
    await openWorkItem();
    expect(within(screen.getByRole('region', { name: 'Stages' })).getByText(/current, cancelled/)).toBeVisible();
    expect(screen.queryByRole('button', { name: /Pause|Resume|Cancel|Retry/ })).toBeNull();
  });

  it('shows the pull request and the review of a review instead of a change', async () => {
    const factory = new FakeFactory().workItem('review');
    factory.on(`GET ${PAGE}/review`, () => answer(example('review')));
    await openWorkItem();
    const chain = card('From the intent to the result');
    expect(chain.getByRole('link', { name: 'Pull request #7' })).toBeVisible();
    expect(chain.getByRole('link', { name: 'Review' })).toBeVisible();
    expect(card('Findings of the review').getByText('The loop never ends')).toBeVisible();
    expect(screen.queryByRole('region', { name: 'Change' })).toBeNull();
    expect(factory.count(`GET ${PAGE}/pull-request`)).toBe(0);
  });

  it('names what does not exist yet', async () => {
    const factory = new FakeFactory().workItem('running');
    factory.on(`GET ${PAGE}/risk`, () => refusal(404, 'There is no assessment of this work item'));
    factory.on(`GET ${PAGE}/usage`, () =>
      answer({ ...example<Usage>('usage'), runs: [], total: { ...example<Usage>('usage').total, calls: 0, costUsd: 0 } }));
    factory.on(`GET ${PAGE}/reports`, () => answer([]));
    await openWorkItem();
    expect(screen.getAllByText('Tier not assessed')).toHaveLength(1);
    expect(card('Runs').getByText('No agent has started yet.')).toBeVisible();
    expect(card('Change').getByText('There is no change yet.')).toBeVisible();
    expect(card('Reports of the agents').getByText('No agent has reported anything yet.')).toBeVisible();
  });

  it('shows an auditor everything but no action', async () => {
    const auditor = { ...example<Session>('session'), role: 'auditor' };
    new FakeFactory(auditor).workItem('blocked');
    await openWorkItem();
    expect(card(/^Blocked/).getByText(/Which country codes are allowed/)).toBeVisible();
    expect(card('Runs').getByText('Succeeded')).toBeVisible();
    expect(screen.queryByRole('textbox')).toBeNull();
    expect(screen.queryByRole('button', { name: /Answer|Retry|Pause|Resume|Cancel/ })).toBeNull();
  });

  it('loads the change only when asked to, and again only when another run left one', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const factory = new FakeFactory().workItem('running');
    factory.on(`GET ${PAGE}/changes`, () => changeAnswer('diff --git a/a.txt b/a.txt\nnew file mode 100644\n--- /dev/null\n+++ b/a.txt\n@@ -0,0 +1 @@\n+new line\n'));
    await openWorkItem();
    expect(factory.count(`GET ${PAGE}/changes`)).toBe(0);

    await userEvent.setup().click(screen.getByRole('button', { name: 'Show the change' }));
    expect(await screen.findByText('new line')).toBeVisible();
    await pass(20_000);
    expect(factory.count(`GET ${PAGE}/changes`)).toBe(1);
    const usage = example<Usage>('usage');
    factory.on(`GET ${PAGE}/usage`, () =>
      answer({ ...usage, runs: usage.runs.map((run) => ({ ...run, status: 'SUCCEEDED' })) }));
    await pass(6_000);
    expect(factory.count(`GET ${PAGE}/changes`)).toBe(2);
  });

  describe('of planned work', () => {
    function planned(changes: object = {}) {
      const factory = new FakeFactory().workItem('planned', changes);
      factory.on(`GET ${PAGE}/usage`, () => answer(example('usage.planned')));
      factory.on(`GET ${PAGE}/tasks`, () => answer(example('tasks')));
      return factory;
    }
    const entries = () => card('Tasks').getAllByRole('heading', { level: 3 }).map((heading) => heading.closest('li'));

    it('shows every task in the order of the plan, in words, with what it waits for', async () => {
      planned();
      const { container } = await openWorkItem();

      const [done, blocked, merging, running, waiting] = entries();
      expect(done).toHaveTextContent('T1 Add the table of country codes');
      expect(done).toHaveTextContent('Done');
      expect(done).toHaveTextContent('Serves AC-1');
      expect(blocked).toHaveTextContent('Blocked');
      expect(blocked).toHaveTextContent('Is a length outside of the table an error?');
      expect(merging).toHaveTextContent('Being merged');
      expect(running).toHaveTextContent('Running');
      expect(running).toHaveTextContent('Serves no acceptance criterion of its own · builds on T1');
      expect(running).toHaveTextContent('00000000-0000-4000-8000-000000000016');
      expect(waiting).toHaveTextContent('Waiting');
      // T1 is done, so it does not wait for that one.
      expect(waiting).toHaveTextContent('Waits for T2, T4.');
      expect(card('Runs').getByText(/task T4/)).toBeVisible();
      await expectAccessible(container);
    });

    it('says when a blocked task can be answered, and no longer once the work is blocked', async () => {
      const factory = planned();
      const page = await openWorkItem();
      expect(card('Tasks').getByText(/can be answered or retried once the other tasks have ended/)).toBeVisible();
      page.unmount();

      factory.workItem('planned', { status: 'BLOCKED', blockedReason: 'Task T2: why', actions: ['ANSWER', 'RETRY'] });
      await openWorkItem();
      expect(card('Tasks').queryByText(/once the other tasks have ended/)).toBeNull();
      expect(card(/^Blocked/).getByText(/Task T2: why/)).toBeVisible();
    });

    it('says that a task waits for a place when nothing else holds it', async () => {
      const [first] = example<Task[]>('tasks');
      planned().on(`GET ${PAGE}/tasks`, () => answer([{ ...first, state: 'WAITING', runs: [] }]));
      await openWorkItem();
      expect(card('Tasks').getByText(/as soon as there is a free place/)).toBeVisible();
    });

    it('shows the rest of the page when the tasks cannot be loaded', async () => {
      planned().on(`GET ${PAGE}/tasks`, () => refusal(503, 'The database does not answer'));
      await openWorkItem();
      expect(card('Tasks').getByText(/The database does not answer/)).toBeVisible();
      expect(card('Runs').getAllByText('Succeeded')).not.toHaveLength(0);
    });

    it('has no such section, and asks for nothing, without a plan', async () => {
      const factory = new FakeFactory().workItem('running');
      await openWorkItem();
      expect(screen.queryByRole('region', { name: 'Tasks' })).toBeNull();
      expect(factory.count(`GET ${PAGE}/tasks`)).toBe(0);
    });

    it('has no change before a task is merged, and loads it again only when another one is', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true });
      const factory = planned();
      const tasks = example<Task[]>('tasks');
      const unmerged = tasks.map((task) => ({ ...task, state: 'RUNNING' }));
      factory.on(`GET ${PAGE}/tasks`, () => answer(unmerged));
      factory.on(`GET ${PAGE}/changes`, () => changeAnswer('diff --git a/a.txt b/a.txt\nnew file mode 100644\n--- /dev/null\n+++ b/a.txt\n@@ -0,0 +1 @@\n+new line\n'));
      await openWorkItem();
      // The Analyst, the Planner and runs of tasks have succeeded.
      expect(card('Change').getByText('There is no change yet.')).toBeVisible();

      factory.on(`GET ${PAGE}/tasks`, () => answer(tasks));
      await pass(6_000);
      await userEvent.setup().click(screen.getByRole('button', { name: 'Show the change' }));
      expect(await screen.findByText('new line')).toBeVisible();
      const usage = example<Usage>('usage.planned');
      factory.on(`GET ${PAGE}/usage`, () =>
        answer({ ...usage, runs: usage.runs.map((run) => ({ ...run, status: 'SUCCEEDED' })) }));
      await pass(20_000);
      expect(factory.count(`GET ${PAGE}/changes`)).toBe(1);

      factory.on(`GET ${PAGE}/tasks`, () => answer(tasks.map((task) => ({ ...task, state: 'DONE' }))));
      await pass(6_000);
      expect(factory.count(`GET ${PAGE}/changes`)).toBe(2);
    });
  });

  it('shows a finished stage without a reload', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const factory = new FakeFactory().workItem('running');
    await openWorkItem();
    factory.workItem('awaiting-approval');
    await pass(6_000);
    expect(within(screen.getByRole('region', { name: 'Stages' })).getByText(/current, waiting for approval/)).toBeVisible();
  });

  it('says that there is no such work item', async () => {
    new FakeFactory();
    open('/work-items/unknown');
    expect(await screen.findByRole('heading', { name: 'There is no such work item' })).toBeVisible();
  });
});

describe('acting', () => {
  it('sends an intent once, however often the button is pressed, and opens its page', async () => {
    const factory = new FakeFactory().workItem('running');
    let accept: (response: Response) => void = () => undefined;
    factory.on('POST /intents', () => new Promise((resolve) => { accept = resolve; }));
    const page = open('/new');
    const user = userEvent.setup();
    const submit = await screen.findByRole('button', { name: 'Submit' });

    await user.click(submit);
    expect(screen.getByLabelText('Repository')).toHaveFocus();
    await user.selectOptions(screen.getByLabelText('Repository'), await screen.findByRole('option', { name: 'my-service' }));
    await user.click(submit);
    expect(screen.getByLabelText('What should change?')).toHaveFocus();
    expect(factory.count('POST /intents')).toBe(0);
    await expectAccessible(page.container);

    await user.type(screen.getByLabelText('What should change?'), 'Validate the IBAN');
    submit.click();
    submit.click();
    await user.click(submit);
    await waitFor(() => {
      expect(factory.sent('POST /intents').map((call) => call.body)).toEqual([
        { repository: 'my-service', text: 'Validate the IBAN' },
      ]);
    });
    expect(factory.count('POST /intents/similar')).toBe(1);
    accept(answer(example('work-item.running'), 202));
    await waitFor(() => {
      expect(page.address()).toBe(PAGE);
    });
  });

  describe('an intent like open work', () => {
    async function submitted(factory: FakeFactory, text = 'Validate the IBAN') {
      factory.workItem('running').on('POST /intents', () => answer(example('work-item.running'), 202));
      const page = open('/new');
      const user = userEvent.setup();
      await user.selectOptions(await screen.findByLabelText('Repository'), await screen.findByText('my-service'));
      await user.type(screen.getByLabelText('What should change?'), text);
      await user.click(screen.getByRole('button', { name: 'Submit' }));
      return { page, user };
    }

    const HEADING = 'Somebody may have asked for this already';

    it('is shown before anything is submitted, and can be submitted anyway', async () => {
      const factory = new FakeFactory().on('POST /intents/similar', () => answer(example('similar-work')));
      const { page, user } = await submitted(factory);

      const found = within(await screen.findByRole('region', { name: HEADING }));
      expect(screen.getByRole('heading', { name: HEADING })).toHaveFocus();
      expect(factory.sent('POST /intents/similar')[0]?.body).toEqual({
        repository: 'my-service',
        text: 'Validate the IBAN',
      });
      const link = found.getByRole('link', { name: 'Validate the IBAN checksum in the payment form' });
      expect(link).toHaveAttribute('href', PAGE);
      expect(link).toHaveAttribute('target', '_blank');
      expect(found.getByText(/No stage yet · ben/)).toBeVisible();
      expect(screen.queryByRole('button', { name: 'Submit' })).toBeNull();
      expect(factory.count('POST /intents')).toBe(0);
      await expectAccessible(page.container);

      await user.dblClick(screen.getByRole('button', { name: 'Submit anyway' }));
      await waitFor(() => {
        expect(page.address()).toBe(PAGE);
      });
      expect(factory.count('POST /intents')).toBe(1);
      expect(factory.count('POST /intents/similar')).toBe(1);
    });

    it.each([
      ['text', async (user: ReturnType<typeof userEvent.setup>) => {
        await user.type(screen.getByLabelText('What should change?'), ' twice');
      }],
      ['repository', async (user: ReturnType<typeof userEvent.setup>) => {
        await user.selectOptions(screen.getByLabelText('Repository'), 'billing');
      }],
    ])('is looked for again after a change of the %s', async (_, change) => {
      const factory = new FakeFactory().on('POST /intents/similar', () => answer(example('similar-work')));
      const { user } = await submitted(factory);
      await screen.findByRole('region', { name: HEADING });

      await change(user);
      expect(screen.queryByRole('region', { name: HEADING })).toBeNull();
      await user.click(screen.getByRole('button', { name: 'Submit' }));
      await screen.findByRole('region', { name: HEADING });
      expect(factory.count('POST /intents/similar')).toBe(2);
      expect(factory.count('POST /intents')).toBe(0);
    });

    it.each([
      ['is refused', () => refusal(503, 'The configured repositories cannot be read at the moment.')],
      ['gets no answer', () => new TypeError('Failed to fetch')],
    ])('is submitted at once if the question %s', async (_, respond) => {
      const { page } = await submitted(new FakeFactory().on('POST /intents/similar', respond));
      await waitFor(() => {
        expect(page.address()).toBe(PAGE);
      });
    });

    it('is submitted after 3 seconds without an answer, and cannot be changed until then', async () => {
      vi.useFakeTimers({ shouldAdvanceTime: true });
      const factory = new FakeFactory().on('POST /intents/similar', () => new Promise(() => undefined));
      const { page } = await submitted(factory);
      expect(screen.getByRole('button', { name: 'Looking for similar work…' })).toBeDisabled();
      expect(screen.getByLabelText('Repository')).toBeDisabled();
      expect(screen.getByLabelText('What should change?')).toHaveAttribute('readonly');
      await pass(2_000);
      expect(factory.count('POST /intents')).toBe(0);
      await pass(1_100);
      expect(factory.sent('POST /intents').map((call) => call.body)).toEqual([
        { repository: 'my-service', text: 'Validate the IBAN' },
      ]);
      await waitFor(() => {
        expect(page.address()).toBe(PAGE);
      });
    });

    it('is not submitted if the page is left before the answer', async () => {
      let found: (response: Response) => void = () => undefined;
      const factory = new FakeFactory().on(
        'POST /intents/similar',
        () => new Promise((resolve) => { found = resolve; }),
      );
      const { page } = await submitted(factory);
      page.unmount();
      found(answer([]));
      await new Promise((resolve) => setTimeout(resolve, 20));
      expect(factory.count('POST /intents')).toBe(0);
    });
  });

  it('answers once and shows how the work goes on', async () => {
    const factory = new FakeFactory().workItem('blocked');
    factory.on(`POST ${PAGE}/answer`, () => {
      factory.workItem('running');
      return answer(example('work-item.running'));
    });
    await openWorkItem();
    const user = userEvent.setup();
    const send = screen.getByRole('button', { name: 'Answer and continue' });

    await user.click(send);
    expect(factory.count(`POST ${PAGE}/answer`)).toBe(0);
    expect(screen.getByLabelText('Your answer')).toHaveFocus();
    await user.type(screen.getByLabelText('Your answer'), 'All of SEPA');
    send.click();
    send.click();

    await waitFor(() => {
      expect(screen.queryByRole('region', { name: /^Blocked/ })).toBeNull();
    });
    expect(factory.sent(`POST ${PAGE}/answer`).map((call) => call.body)).toEqual([{ answer: 'All of SEPA' }]);
  });

  it('offers exactly the actions that the state allows', async () => {
    const factory = new FakeFactory().workItem('running', { status: 'PAUSED', actions: ['CANCEL', 'RESUME'] });
    factory.on(`POST ${PAGE}/resume`, () => {
      factory.workItem('running');
      return answer(example('work-item.running'));
    });
    factory.on(`POST ${PAGE}/pause`, () => answer(example('work-item.running')));
    await openWorkItem();
    expect(screen.queryByRole('button', { name: 'Pause' })).toBeNull();
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: 'Resume' }));
    await user.click(await screen.findByRole('button', { name: 'Pause' }));
    expect(factory.count(`POST ${PAGE}/resume`)).toBe(1);
    expect(factory.count(`POST ${PAGE}/pause`)).toBe(1);
  });

  it('asks before it cancels, and says what will be lost', async () => {
    const factory = new FakeFactory().workItem('running');
    factory.on(`POST ${PAGE}/cancel`, () => {
      factory.workItem('cancelled');
      return answer(example('work-item.cancelled'));
    });
    const page = await openWorkItem();
    const user = userEvent.setup();

    await user.click(screen.getByRole('button', { name: 'Cancel the work' }));
    const dialog = screen.getByRole('dialog', { name: 'Cancel this work item?' });
    expect(dialog).toHaveTextContent('This cannot be undone');
    expect(factory.count(`POST ${PAGE}/cancel`)).toBe(0);
    await expectAccessible(page.container);
    await user.click(within(dialog).getByRole('button', { name: 'No, keep it' }));
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(factory.count(`POST ${PAGE}/cancel`)).toBe(0);

    await user.click(screen.getByRole('button', { name: 'Cancel the work' }));
    await user.click(screen.getByRole('button', { name: 'Yes, cancel the work' }));
    expect(await screen.findByText('Cancelled')).toBeVisible();
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('shows why an action was refused, and the state that somebody else brought about', async () => {
    const factory = new FakeFactory().workItem('blocked');
    factory.on(`POST ${PAGE}/retry`, () => {
      factory.workItem('cancelled');
      return refusal(409, 'The work item is CANCELLED, so it cannot be retried');
    });
    await openWorkItem();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Retry without an answer' }));

    expect(await screen.findByText('Cancelled')).toBeVisible();
    expect(screen.getByRole('alert')).toHaveTextContent('The work item is CANCELLED, so it cannot be retried');
  });

  it('names the call of the API, and who may make it, where the portal has no way on', async () => {
    const factory = new FakeFactory().workItem('blocked', { stage: 'test' } satisfies Partial<WorkItem>);
    const { unmount } = await openWorkItem();
    expect(card(/^Blocked/).getByText(/accepted-findings/)).toBeVisible();
    expect(card(/^Blocked/).getByText(/approver role security who did not request/)).toBeVisible();
    // The other finding is accepted already.
    expect(card(/^Blocked/).getAllByText(/fp-/)).toHaveLength(1);
    expect(card(/^Blocked/).queryByText(/budget is used up/)).toBeNull();
    unmount();

    factory.on(`GET ${PAGE}/verifications`, () => answer([] satisfies Verification[]));
    factory.on(`GET ${PAGE}/budget`, () => answer({ ...example<Budget>('budget'), leftUsd: 0 }));
    await openWorkItem();
    expect(card(/^Blocked/).getByText(/an operator must raise it/)).toBeVisible();
    expect(card(/^Blocked/).getByText(`PUT ${PAGE}/budget`)).toBeVisible();
  });

  it('delivers again without an answer', async () => {
    const factory = new FakeFactory().workItem('blocked', { delivering: true, actions: ['RETRY', 'CANCEL'] });
    factory.on(`GET ${PAGE}/pull-request`, () => answer(example<PullRequest>('pull-request.failed')));
    await openWorkItem();
    expect(screen.getByRole('region', { name: 'Blocked while opening the pull request' })).toBeVisible();
    expect(screen.queryByRole('textbox')).toBeNull();
    expect(screen.getByRole('button', { name: 'Try to open the pull request again' })).toBeVisible();
    expect(card('From the intent to the result').getByText('GitHub refused the push')).toBeVisible();
  });
});

describe('the specification of a work item', () => {
  async function specified(versions: unknown, work = 'awaiting-approval') {
    const factory = new FakeFactory().workItem(work);
    factory.on(`GET ${PAGE}/specifications`, () => answer(versions));
    return { factory, page: await openWorkItem() };
  }

  it('shows the latest version, and that nobody approved it yet', async () => {
    const { page } = await specified(example('specifications.written'), 'specified');

    const shown = card('Specification');
    expect(shown.getByText('Version 2')).toBeVisible();
    expect(shown.getByText('Not approved')).toBeVisible();
    expect(shown.getByText('Lower case letters are accepted.')).toBeVisible();
    expect(shown.queryByText('The message names the country.')).toBeNull();
    expect(shown.queryByText(/tested|test covers/)).toBeNull();
    expect(screen.getByRole('region', { name: 'Stages' })).toHaveTextContent('then approval by the requester');
    await expectAccessible(page.container);
  });

  it('shows criteria that nobody tested as that, not as open or passed', async () => {
    await specified(example('specifications.approved'));

    const shown = card('Specification');
    expect(shown.getByText('Approved')).toBeVisible();
    expect(shown.getByText(/by ann/)).toBeVisible();
    expect(shown.getAllByText('Not tested yet')).toHaveLength(3);
    expect(shown.queryByText(/No test covers it|Covered by a test|Not reported/)).toBeNull();
  });

  it('shows for each criterion the tests that an agent says cover it', async () => {
    const { page } = await specified(example('specifications.tested'));

    const shown = card('Specification');
    expect(shown.getByText(/is what the agent “tester” says/)).toBeVisible();
    const criteria = shown.getAllByRole('listitem').slice(0, 3).map((item) => item.textContent);
    expect(criteria).toEqual([
      'AC-1Covered by a testAn IBAN with a wrong checksum is refused with a message at the field.IbanTest.refusesAWrongChecksum',
      'AC-3No test covers itAn IBAN without spaces is accepted.The form has no test bench.',
      'AC-4Not reportedLower case letters are accepted.',
    ]);
    expect(shown.queryByText('Not tested yet')).toBeNull();
    await expectAccessible(page.container);
  });

  it('shows no section for work without the stage', async () => {
    await specified([]);
    expect(screen.queryByRole('region', { name: 'Specification' })).toBeNull();
  });

  it('says when it cannot be loaded', async () => {
    const factory = new FakeFactory().workItem('awaiting-approval');
    factory.on(`GET ${PAGE}/specifications`, () => refusal(500, 'broken'));
    await openWorkItem();
    expect(card('Specification').getByRole('alert')).toBeVisible();
  });

  it('knows that a run that wrote a specification left no change', async () => {
    const factory = new FakeFactory().workItem('specified');
    factory.on(`GET ${PAGE}/specifications`, () => answer(example<Specification[]>('specifications.written')));
    const usage = example<Usage>('usage');
    factory.on(`GET ${PAGE}/usage`, () =>
      answer({ ...usage, runs: [{ ...usage.runs[0], stage: 'specify', agentRole: 'analyst', status: 'SUCCEEDED' }] }));
    await openWorkItem();
    expect(card('Change').getByText('There is no change yet.')).toBeVisible();
  });
});

describe('a diagnosis of a failed build', () => {
  it('shows the commit, the failed checks, the words of the agent and the comment', async () => {
    const factory = new FakeFactory();
    factory.workItem('review', { kind: 'DIAGNOSIS', pullRequest: null });
    factory.on(`GET ${PAGE}/diagnosis`, () => answer(example('diagnosis')));
    const { container } = await openWorkItem();

    const diagnosis = card('Diagnosis');
    expect(diagnosis.getByText('9f2c4a0d6a1f3e7b8c5d2e1f0a9b8c7d6e5f4a3b')).toBeVisible();
    expect(diagnosis.getByRole('link', { name: 'build' })).toBeVisible();
    expect(diagnosis.getAllByText(/In the words of the agent/)).not.toHaveLength(0);
    expect(diagnosis.getByText('A defect in the code', { exact: false })).toBeVisible();
    expect(card('From the intent to the result').getByRole('link', { name: 'Comment' })).toBeVisible();
    expect(screen.queryByRole('region', { name: 'Change' })).toBeNull();
    await expectAccessible(container);
  });
});
