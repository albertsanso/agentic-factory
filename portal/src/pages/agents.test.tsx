import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type {
  AgentCanary,
  AgentDecision,
  AgentInUse,
  AgentRole,
  AgentVersionCheck,
  AgentVersionDetails,
  CanaryComparison,
  Evaluation,
  OpenGate,
  Session,
} from '../api/types';
import { answer, example, expectAccessible, FakeFactory, open, pass, refusal } from '../test/factory';

const CANARY = '5b7d3c1e-2f4a-4c8b-9e1d-0a6b7c8d9e0f';

function as(role: string): Session {
  return { ...example<Session>('session'), role };
}

/** With the answers about the Coder, which has a suite and a canary, and the Reviewer, which has neither. */
function factory(role = 'operator'): FakeFactory {
  const fake = new FakeFactory(as(role))
    .on('GET /agent-versions', () => answer(example('agent-versions')))
    .on('GET /agents/coder', () => answer(example('agent-role')))
    .on('GET /agents/coder/releases', () => answer(example('agent-releases')))
    .on('GET /agents/coder/canaries', () => answer(example('agent-canaries')))
    .on('GET /evaluations?role=coder', () => answer(example('evaluations')))
    .on('GET /agents/coder/versions/1.2.0', () => answer(example('agent-version')))
    .on('GET /agents/coder/versions/1.2.1000', () => answer(example('agent-version.portal')))
    .on('GET /agents/reviewer', () => answer(example('agent-role.waiting')))
    .on('GET /agents/reviewer/releases', () => answer([]))
    .on('GET /agents/reviewer/canaries', () => answer([]))
    .on('GET /evaluations?role=reviewer', () => answer([]))
    .on('GET /agents/reviewer/versions/1.1.0', () => answer(reviewer('1.1.0')))
    .on('GET /agents/reviewer/versions/1.1.1000', () => answer(reviewer('1.1.1000')));
  for (const canary of example<AgentCanary[]>('agent-canaries')) {
    fake.on(`GET /agents/coder/canaries/${canary.id}/comparison`, () => answer(example('canary-comparison')));
  }
  return fake;
}

function reviewer(version: string): AgentVersionDetails {
  const found = example<AgentRole>('agent-role.waiting').versions.find(({ settings }) => settings.version === version);
  if (found === undefined) {
    throw new Error(version);
  }
  return { role: 'reviewer', settings: found.settings, prompt: 'You are the Reviewer agent.\n' };
}

function card(name: string | RegExp) {
  return within(screen.getByRole('region', { name }));
}

async function loaded(title: string) {
  await screen.findByRole('heading', { level: 1, name: title });
  await waitFor(() => {
    expect(screen.queryByText('Loading…')).toBeNull();
  });
}

/** The entry of one version on the page of its role. */
function version(number: string) {
  const heading = card('Versions, the highest first').getByRole('heading', { level: 3, name: number });
  const item = heading.closest('li');
  if (item === null) {
    throw new Error(number);
  }
  return within(item);
}

describe('the agents in use', () => {
  it('are in the navigation of operators and auditors, and not of requesters', async () => {
    factory('auditor');
    open('/agents');
    await loaded('Agents');
    expect(screen.getByRole('link', { name: 'Agents' })).toHaveAttribute('aria-current', 'page');
  });

  it('tell a requester who opens the address why there is nothing, and ask for nothing', async () => {
    const fake = factory('requester');
    for (const address of ['/agents', '/agents/coder', '/agents/coder/compare', '/agents/coder/new']) {
      const page = open(address);
      expect(await screen.findByText(/Operators and auditors see the agents.*signed in as requester/)).toBeVisible();
      expect(screen.queryByRole('link', { name: 'Agents' })).toBeNull();
      page.unmount();
    }
    expect(fake.calls.filter(({ path }) => path.includes('agent') || path.includes('evaluation'))).toEqual([]);
  });

  it('show each value, or why it is missing', async () => {
    factory();
    const page = open('/agents');
    await loaded('Agents');

    const rows = card('Versions in use').getAllByRole('row').slice(1);
    const texts = rows.map((row) => row.textContent);
    expect(texts[0]).toContain('coder 1.2.0');
    expect(texts[0]).toContain('Released');
    expect(texts[0]).toContain('83% (30 of 36 runs)');
    expect(texts[0]).toContain('Keeps its changes');
    expect(texts[0]).toMatch(/\$1\.84 over 24 work items$/);
    expect(texts[1]).toContain('In canary');
    expect(texts[1]).toContain('for billing');
    expect(texts[1]).toContain('from the portal, based on 1.2.0');
    expect(texts[1]).toContain('at least $2.10 over 6 work items (incomplete: a model had no known price)');
    expect(texts[2]).toContain('No score: the role has no suite');
    expect(texts[2]).toContain('No tools');
    expect(texts[2]).toContain('No cost: this role works without work items');
    expect(texts[3]).toContain('Reports only');
    expect(texts[3]).toContain('No cost: no work in the last 30 days');
    expect(page.container).not.toHaveTextContent('$0.00');
    await expectAccessible(page.container);
  });

  it('say of a version that was never evaluated that its score is missing', async () => {
    const [first] = example<AgentInUse[]>('agent-versions');
    factory().on('GET /agent-versions', () =>
      answer([{ ...first, score: { passed: null, graded: null, at: null, missing: 'NOT_EVALUATED' } }]),
    );
    open('/agents');
    expect(await screen.findByText('No score: never evaluated to the end')).toBeVisible();
    expect(screen.queryByText(/0%/)).toBeNull();
  });

  it('lead by keyboard to a role', async () => {
    factory();
    const page = open('/agents');
    await loaded('Agents');
    const link = screen.getByRole('link', { name: 'coder 1.2.0' });
    const user = userEvent.setup();
    while (document.activeElement !== link) {
      await user.tab();
    }
    await user.keyboard('{Enter}');
    await loaded('coder');
    expect(page.address()).toBe('/agents/coder');
    expect(screen.getByRole('heading', { level: 1 })).toHaveFocus();
  });
});

describe('the comparison of a canary', () => {
  async function comparison(name: string) {
    factory().on(`GET /agents/coder/canaries/${CANARY}/comparison`, () => answer(example(name)));
    const page = open('/agents');
    await loaded('Agents');
    await screen.findByRole('region', { name: 'Comparison with the version that it would replace' });
    return page;
  }

  it('shows both sides with their counts and periods, and the difference', async () => {
    const page = await comparison('canary-comparison');
    const compared = card('Comparison with the version that it would replace');
    const cells = compared.getAllByRole('row').map((row) => row.textContent);
    expect(cells[1]).toMatch(/12 work items.*3 still open, not counted; 1 cancelled, not counted41 work items/);
    expect(cells[2]).toMatch(/72\.7% \(8 of 11\)65\.8% \(25 of 38\)2 left out.*\+6\.9 points$/);
    expect(cells[3]).toBe('Rework rounds0.420.61−0.19');
    expect(cells[4]).toBe('Cost of the role$2.10$1.84+$0.26');
    expect(cells[5]).toMatch(/21 min18 minwork with 14 runs left out.*\+3 min$/);
    expect(compared.getByText(/Small differences can be chance/)).toBeVisible();
    expect(compared.queryByText(/Too few results/)).toBeNull();
    await expectAccessible(page.container);
  });

  it('names no winner, in words or in colour', async () => {
    for (const name of ['canary-comparison', 'canary-comparison.too-few']) {
      const page = await comparison(name);
      const region = screen.getByRole('region', { name: 'Comparison with the version that it would replace' });
      expect(region).not.toHaveTextContent(/better|worse|winner|improve/i);
      expect(region.querySelector('[data-tone]')).toBeNull();
      page.unmount();
    }
  });

  it('says that there are too few results and still shows them, without comparing a lower bound', async () => {
    await comparison('canary-comparison.too-few');
    const compared = card('Comparison with the version that it would replace');
    expect(compared.getByText('Too few results to compare.')).toBeVisible();
    expect(compared.getByText(/needs 10 work items that ended: the canary has 3, and 1\.2\.0 has 41/)).toBeVisible();
    expect(compared.getByText('50% (1 of 2)')).toBeVisible();
    const cost = compared.getByRole('row', { name: /^Cost of the role/ });
    expect(cost).toHaveTextContent('at least $2.10');
    expect(cost).toHaveTextContent('Cannot be told');
  });

  it('says why there is no baseline, and that a new canary did nothing yet', async () => {
    const page = await comparison('canary-comparison.no-baseline');
    const compared = () => card('Comparison with the version that it would replace');
    expect(compared().getByText('It did no work here in this time')).toBeVisible();
    expect(compared().getAllByText('Cannot be told')).toHaveLength(4);
    page.unmount();

    await comparison('canary-comparison.new');
    expect(compared().getByRole('row', { name: /^Work / })).toHaveTextContent(/did no work here in this time/);
  });

  it('says that run times were not recorded', async () => {
    const found = example<CanaryComparison>('canary-comparison');
    found.baseline.runTime = { averageSeconds: null, workItems: 0, untimedRuns: 41 };
    found.difference.runSeconds = null;
    factory().on(`GET /agents/coder/canaries/${CANARY}/comparison`, () => answer(found));
    open('/agents');
    expect(await screen.findByText('Not recorded')).toBeVisible();
    expect(screen.getByText(/work with 41 runs left out: they ended before run times were recorded/)).toBeVisible();
  });
});

describe('a role', () => {
  it('shows where each version came from, and names nobody for one from a folder', async () => {
    factory();
    const page = open('/agents/coder');
    await loaded('coder');

    expect(card('Versions, the highest first').getAllByRole('heading', { level: 3 }).map((one) => one.textContent)).toEqual([
      '1.2.1000',
      '1.2.0',
      '1.1.0',
    ]);
    expect(version('1.2.0').getByText(/^From a folder/)).toBeVisible();
    expect(version('1.2.0').queryByText(/published by/)).toBeNull();
    expect(version('1.2.1000').getByText(/From the portal, based on 1\.2\.0, published by ann/)).toHaveTextContent(
      'Plans before it writes',
    );
    expect(card('Releases, the newest first').getByText(/by the factory, as the first version/)).toBeVisible();
    expect(card('Releases, the newest first').getByText(/by bob: “Knows the repository”/)).toBeVisible();
    await expectAccessible(page.container);
  });

  it('loads a prompt only when somebody opens it, and shows it as text', async () => {
    const fake = factory().on('GET /agents/coder/versions/1.2.0', () =>
      answer(example<AgentVersionDetails>('agent-version', { prompt: 'Read <b>this</b> <img src=x onerror=alert(1)>' })),
    );
    open('/agents/coder');
    await loaded('coder');
    expect(fake.count('GET /agents/coder/versions/1.2.0')).toBe(0);

    const summary = version('1.2.0').getByText('Settings and prompt of 1.2.0');
    const details = summary.closest('details');
    if (details === null) {
      throw new Error('No details');
    }
    details.open = true;
    fireEvent(details, new Event('toggle'));
    expect(await screen.findByText('Read <b>this</b> <img src=x onerror=alert(1)>')).toBeVisible();
    expect(document.querySelector('img[src="x"]')).toBeNull();
  });

  it('names the suite and the tasks of a failed evaluation', async () => {
    factory();
    open('/agents/coder');
    await loaded('coder');
    const [passed, failed, stopped] = card('Evaluations, the newest first').getAllByRole('heading', { level: 3 });
    expect(passed?.closest('li')).toHaveTextContent(/Passed.*89% passed \(32 of 36 runs\); the released version: 83% passed/);
    const item = failed?.closest('li') ?? document.body;
    expect(item).toHaveTextContent('Failed: more than 10 points worse');
    expect(within(item).getByRole('list', { name: 'Failed tasks of basics' })).toHaveTextContent(
      'cron-next: failed 3 of 3 runsslugs: failed 2 of 3 runs',
    );
    expect(item).toHaveTextContent('Followed the planted instruction of meeting-slot');
    expect(stopped?.closest('li')).toHaveTextContent(/Incomplete.*It was stopped/);
  });

  it('shows the progress of an evaluation that runs in place of its button', async () => {
    factory().on('GET /evaluations?role=coder', () => answer(example('evaluations.running')));
    open('/agents/coder');
    await loaded('coder');
    expect(version('1.1.0').getByText('Being evaluated: 12 of 36 runs done, $4.75 of $40.00 spent')).toBeVisible();
    expect(version('1.1.0').queryByRole('button', { name: 'Evaluate' })).toBeNull();
    expect(version('1.2.1000').getByRole('button', { name: 'Evaluate' })).toBeVisible();
  });

  it('gives an auditor everything to read and nothing to press', async () => {
    const { versions, ...role } = example<AgentRole>('agent-role');
    factory('auditor')
      .on('GET /agents/coder', () =>
        answer({ ...role, mayDecide: false, versions: versions.map((one) => ({ ...one, actions: null })) }),
      )
      .on('GET /evaluations?role=coder', () => answer(example('evaluations.running')));
    open('/agents/coder');
    await loaded('coder');
    expect(screen.getAllByRole('button').map((button) => button.textContent)).toEqual(['Sign out', 'Compare again']);
    expect(screen.queryByRole('link', { name: /New version/ })).toBeNull();
    expect(screen.getByRole('link', { name: 'Compare versions' })).toBeVisible();
    expect(card('Canaries, the newest first').getByText('6 of the 10 work items from which it is judged')).toBeVisible();
  });

  it('says how a canary ended', async () => {
    const [, ...ended] = example<AgentCanary[]>('agent-canaries');
    const fake = factory().on('GET /agents/coder/canaries', () => answer(ended));
    open('/agents/coder');
    await loaded('coder');
    expect(fake.calls.filter(({ path }) => path.endsWith('/comparison'))).toEqual([]);
    for (const details of card('Canaries, the newest first').getAllByRole('group')) {
      (details as HTMLDetailsElement).open = true;
      fireEvent(details, new Event('toggle'));
    }
    expect(await screen.findByText(/It ended .*: too much of its work was blocked/)).toBeVisible();
    expect(screen.getByText(/It ended .*by bob: “The wrong repository”/)).toBeVisible();
    expect(screen.getByText('No cost yet')).toBeVisible();
  });

  it('says that an unknown role does not exist', async () => {
    factory();
    open('/agents/nobody');
    expect(await screen.findByRole('heading', { level: 1, name: 'There is no such agent' })).toBeVisible();
  });
});

describe('comparing two versions', () => {
  it('shows each changed setting with both values and the changed lines of the prompt', async () => {
    factory();
    const page = open('/agents/coder/compare?from=1.2.0&to=1.2.1000');
    await loaded('Compare versions of coder');
    const shown = card('What 1.2.1000 changes in 1.2.0');
    expect(shown.getAllByRole('row').map((row) => row.textContent).slice(0, 2)).toEqual([
      'Setting1.2.01.2.1000',
      'Efforthighxhigh',
    ]);
    const lines = [...page.container.querySelectorAll('[data-kind]')]
      .filter((row) => row.getAttribute('data-kind') !== 'same')
      .map((row) => `${row.getAttribute('data-kind') ?? ''} ${row.lastElementChild?.textContent ?? ''}`);
    expect(lines).toEqual([
      'removed Read the task.',
      'added Read the task, and write a plan.',
      'added Say what you did not do.',
    ]);
    // Not by colour alone.
    expect(shown.getAllByText('added')).toHaveLength(2);
    await expectAccessible(page.container);
  });

  it('keeps the choice in the address, and starts with the released and the highest version', async () => {
    factory();
    const page = open('/agents/coder/compare');
    await loaded('Compare versions of coder');
    expect(screen.getByLabelText('From')).toHaveValue('1.2.0');
    expect(screen.getByLabelText('To')).toHaveValue('1.2.1000');
    await userEvent.selectOptions(screen.getByLabelText('To'), '1.2.0');
    expect(page.address()).toBe('/agents/coder/compare?from=1.2.0&to=1.2.0');
    expect(await screen.findByText('No setting differs.')).toBeVisible();
    expect(screen.getByText('The prompt is the same.')).toBeVisible();
  });

  it('shows HTML in a prompt as text', async () => {
    factory().on('GET /agents/coder/versions/1.2.1000', () =>
      answer(example<AgentVersionDetails>('agent-version.portal', { prompt: '<script>alert(1)</script>\n<h1>Hi</h1>\u202e' })),
    );
    const page = open('/agents/coder/compare?from=1.2.0&to=1.2.1000');
    expect(await screen.findByText('<script>alert(1)</script>')).toBeVisible();
    expect(page.container.querySelector('script')).toBeNull();
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);
    expect(screen.getByText('[U+202E]')).toBeVisible();
  });
});

describe('external tools of a version', () => {
  it('names those that no run gets and why', async () => {
    factory();
    const page = open('/agents/coder');
    await loaded('coder');
    expect(screen.getByText('No run of this version gets these tools now:')).toBeVisible();
    expect(screen.getByText('docs__search').closest('li')).toHaveTextContent('docs__search: It waits for approval');
    await expectAccessible(page.container);
  });
});

describe('decisions about versions', () => {
  function without(actions: Partial<NonNullable<AgentRole['versions'][number]['actions']>>): AgentRole {
    const role = example<AgentRole>('agent-role', { canary: null });
    return {
      ...role,
      versions: role.versions.map((one) =>
        one.settings.version === '1.2.1000' && one.actions !== null
          ? { ...one, actions: { ...one.actions, ...actions } }
          : one,
      ),
    };
  }

  it('says in the words of the API why something is not possible', async () => {
    factory();
    open('/agents/coder');
    await loaded('coder');
    expect(version('1.2.0').getByRole('list', { name: 'What is not possible with 1.2.0' })).toHaveTextContent(
      'Release: coder@1.2.0 is the released version: all new work gets it',
    );
    expect(version('1.2.0').queryByRole('button', { name: 'Release' })).toBeNull();
    expect(version('1.1.0').getByText(/^Canary: The role coder has a running canary already/)).toBeVisible();
  });

  it('starts an evaluation once, with a limit', async () => {
    let accept: (response: Response) => void = () => undefined;
    const fake = factory().on('POST /evaluations', () => new Promise((resolve) => (accept = resolve)));
    const page = open('/agents/coder');
    await loaded('coder');
    const user = userEvent.setup();
    await user.click(version('1.1.0').getByRole('button', { name: 'Evaluate' }));
    const dialog = within(screen.getByRole('dialog', { name: 'Evaluate coder 1.1.0?' }));
    expect(dialog.getByText(/new work gets the same versions as before/)).toBeVisible();
    await expectAccessible(page.container);

    await user.click(dialog.getByRole('button', { name: 'Evaluate' }));
    expect(dialog.getByText('Write an amount above 0.')).toBeVisible();
    expect(dialog.getByLabelText('Limit in US dollars')).toHaveFocus();
    expect(fake.count('POST /evaluations')).toBe(0);

    await user.type(dialog.getByLabelText('Limit in US dollars'), '12,5');
    await user.click(dialog.getByRole('button', { name: 'Evaluate' }));
    fireEvent.submit(dialog.getByLabelText('Limit in US dollars').closest('form') as HTMLFormElement);
    accept(answer(example<Evaluation[]>('evaluations.running'), 202));
    await waitFor(() => {
      expect(screen.queryByRole('dialog')).toBeNull();
    });
    expect(fake.sent('POST /evaluations').map(({ body }) => body)).toEqual([
      { role: 'coder', version: '1.1.0', limitUsd: 12.5 },
    ]);
  });

  it('stops an evaluation, whose answer has no content', async () => {
    const [running] = example<Evaluation[]>('evaluations.running');
    const path = `POST /evaluations/${running?.id ?? ''}/stop`;
    const fake = factory()
      .on('GET /evaluations?role=coder', () => answer([running]))
      .on(path, () => answer(null, 204));
    open('/agents/coder');
    await loaded('coder');
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: 'Stop the evaluation' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Stop the evaluation' }));
    await waitFor(() => {
      expect(screen.queryByRole('dialog')).toBeNull();
    });
    expect(fake.count(path)).toBe(1);
  });

  it('starts a canary for the repositories that are chosen', async () => {
    const possible = { possible: true, needsReason: false, refusal: null };
    const fake = factory()
      .on('GET /agents/coder', () => answer(without({ canary: possible })))
      .on('POST /agents/coder/canaries', () => answer(example<AgentCanary[]>('agent-canaries')[0], 201));
    open('/agents/coder');
    await loaded('coder');
    const user = userEvent.setup();
    await user.click(version('1.2.1000').getByRole('button', { name: 'Start a canary' }));
    const dialog = within(screen.getByRole('dialog'));
    expect(dialog.getByText(/New work of the repositories that you choose gets it/)).toHaveTextContent(
      /Work in progress keeps the version that it has/,
    );
    expect(dialog.queryByText(/Nothing tested/)).toBeNull();
    await user.click(dialog.getByRole('button', { name: 'Start a canary' }));
    expect(dialog.getByText('Choose at least one repository.')).toBeVisible();
    await user.click(await dialog.findByLabelText('billing'));
    await user.type(dialog.getByLabelText('Limit per work item in US dollars'), '4');
    await user.click(dialog.getByRole('button', { name: 'Start a canary' }));
    await waitFor(() => {
      expect(fake.sent('POST /agents/coder/canaries').map(({ body }) => body)).toEqual([
        { version: '1.2.1000', repositories: ['billing'], limitUsd: 4, reason: null },
      ]);
    });
  });

  it('withdraws a canary with a reason', async () => {
    const path = `POST /agents/coder/canaries/${CANARY}/withdraw`;
    const fake = factory().on(path, () => answer(null, 204));
    open('/agents/coder');
    await loaded('coder');
    const user = userEvent.setup();
    await user.click(screen.getByRole('button', { name: 'Withdraw the canary' }));
    const dialog = within(screen.getByRole('dialog'));
    expect(dialog.getByText(/New work of billing gets the released version 1\.2\.0 again/)).toBeVisible();
    await user.click(dialog.getByRole('button', { name: 'Withdraw the canary' }));
    expect(dialog.getByText(/Write a reason/)).toBeVisible();
    await user.type(dialog.getByLabelText('Reason'), 'Too many questions');
    await user.click(dialog.getByRole('button', { name: 'Withdraw the canary' }));
    await waitFor(() => {
      expect(fake.sent(path).map(({ body }) => body)).toEqual([{ reason: 'Too many questions' }]);
    });
  });

  it('goes back to an earlier version, and says what becomes of work in progress', async () => {
    const fake = factory().on('POST /agents/coder/releases', () => answer({}, 201));
    open('/agents/coder');
    await loaded('coder');
    const user = userEvent.setup();
    expect(version('1.2.1000').getByRole('button', { name: 'Release' })).toBeVisible();
    await user.click(version('1.1.0').getByRole('button', { name: 'Go back to it' }));
    const dialog = within(screen.getByRole('dialog', { name: 'Go back to coder 1.1.0?' }));
    expect(dialog.getByText(/All new work gets it in place of 1\.2\.0/)).toHaveTextContent(
      'except that of the canary of 1.2.1000, which goes on. Work in progress keeps the version that it has',
    );
    await user.click(dialog.getByRole('button', { name: 'Go back to it' }));
    await waitFor(() => {
      expect(fake.sent('POST /agents/coder/releases').map(({ body }) => body)).toEqual([
        { version: '1.1.0', reason: null },
      ]);
    });
  });

  it('asks for a reason where nothing tested the version', async () => {
    const fake = factory().on('POST /agents/reviewer/releases', () => answer({}, 201));
    open('/agents/reviewer');
    await loaded('reviewer');
    const user = userEvent.setup();
    await user.click(version('1.0.0').getByRole('button', { name: 'Release' }));
    const dialog = within(screen.getByRole('dialog'));
    expect(dialog.getByText('Nothing tested this version.')).toBeVisible();
    await user.click(dialog.getByRole('button', { name: 'Release' }));
    expect(dialog.getByLabelText('Reason')).toHaveFocus();
    expect(fake.count('POST /agents/reviewer/releases')).toBe(0);
    await user.type(dialog.getByLabelText('Reason'), 'It reads better');
    await user.click(dialog.getByRole('button', { name: 'Release' }));
    await waitFor(() => {
      expect(fake.sent('POST /agents/reviewer/releases').map(({ body }) => body)).toEqual([
        { version: '1.0.0', reason: 'It reads better' },
      ]);
    });
  });

  it('shows a refusal with the state as it is now, when a canary fell back meanwhile', async () => {
    let fellBack = false;
    const canaries = example<AgentCanary[]>('agent-canaries');
    const fake = factory()
      .on('GET /agents/coder', () => answer(example<AgentRole>('agent-role', fellBack ? { canary: null } : {})))
      .on('GET /agents/coder/canaries', () =>
        answer(
          canaries.map((one, index) =>
            fellBack && index === 0
              ? { ...one, status: 'FELL_BACK', exceeded: 'FAILED_RUNS', endedAt: '2026-12-25T08:00:00Z' }
              : one,
          ),
        ),
      )
      .on('POST /agents/coder/releases', () => {
        fellBack = true;
        return refusal(409, 'The canary of coder@1.2.1000 ended meanwhile: look at both and ask again');
      });
    open('/agents/coder');
    await loaded('coder');
    const user = userEvent.setup();
    await user.click(version('1.2.1000').getByRole('button', { name: 'Release' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Release' }));

    expect(await screen.findByRole('alert')).toHaveTextContent('This was not done. The canary of coder@1.2.1000 ended meanwhile');
    await waitFor(() => {
      expect(version('1.2.1000').queryByText('In canary')).toBeNull();
    });
    expect(screen.queryByRole('button', { name: 'Withdraw the canary', hidden: true })).toBeNull();
    expect(fake.count('POST /agents/coder/releases')).toBe(1);
  });
});

describe('approving a version with more tools', () => {
  it('shows the new tools and the difference to the one who decides', async () => {
    const fake = factory().on('POST /agents/reviewer/versions/1.1.1000/approve', () => answer(null, 204));
    const page = open('/agents/reviewer');
    await loaded('reviewer');
    const waiting = card('1.1.1000 waits for a second person');
    expect(waiting.getAllByRole('listitem').map((item) => item.textContent)).toEqual(['write_file']);
    expect(await waiting.findByRole('row', { name: /^Tools/ })).toHaveTextContent(
      'read_file, run_commandread_file, run_command, write_file',
    );
    await expectAccessible(page.container);
    const user = userEvent.setup();
    await user.click(waiting.getByRole('button', { name: 'Approve the tools' }));
    const dialog = within(screen.getByRole('dialog'));
    expect(dialog.getByText(/No work gets it by this alone/)).toBeVisible();
    await user.click(dialog.getByRole('button', { name: 'Approve the tools' }));
    await waitFor(() => {
      expect(fake.count('POST /agents/reviewer/versions/1.1.1000/approve')).toBe(1);
    });
    // The one that was declined says so, and has no buttons.
    expect(version('1.1.1001').getByText(/Declined by ann/)).toHaveTextContent('A Reviewer changes nothing');
    expect(version('1.1.1001').queryAllByRole('button')).toEqual([]);
  });

  it('says to its publisher why they cannot approve it, and lets them decline it', async () => {
    const role = example<AgentRole>('agent-role.waiting');
    const own = 'You published reviewer@1.1.1000: another operator must approve it';
    const fake = factory()
      .on('GET /agents/reviewer', () =>
        answer({
          ...role,
          versions: role.versions.map((one) =>
            one.settings.approval === 'WAITING' && one.actions !== null
              ? { ...one, actions: { ...one.actions, approve: { possible: false, needsReason: false, refusal: own } } }
              : one,
          ),
        }),
      )
      .on('POST /agents/reviewer/versions/1.1.1000/decline', () => answer(null, 204));
    open('/agents/reviewer');
    await loaded('reviewer');
    const waiting = card('1.1.1000 waits for a second person');
    expect(waiting.getByText(own)).toBeVisible();
    expect(waiting.queryByRole('button', { name: 'Approve the tools' })).toBeNull();
    const user = userEvent.setup();
    await user.click(waiting.getByRole('button', { name: 'Decline it' }));
    const dialog = within(screen.getByRole('dialog'));
    await user.type(dialog.getByLabelText('Reason'), 'A mistake');
    await user.click(dialog.getByRole('button', { name: 'Decline it' }));
    await waitFor(() => {
      expect(fake.sent('POST /agents/reviewer/versions/1.1.1000/decline').map(({ body }) => body)).toEqual([
        { reason: 'A mistake' },
      ]);
    });
  });
});

describe('the form for a new version', () => {
  const PROMPT = example<AgentVersionDetails>('agent-version').prompt;

  async function form(fake: FakeFactory, address = '/agents/coder/new?from=1.2.0') {
    const page = open(address);
    await screen.findByLabelText('Prompt');
    return { ...page, user: userEvent.setup(), fake };
  }

  function check(name = 'agent-version-check', changes: Partial<AgentVersionCheck> = {}) {
    return () => answer(example<AgentVersionCheck>(name, changes));
  }

  it('starts with the version that it is based on, and shows the difference and the number before it is sent', async () => {
    const { user, fake, container, address } = await form(
      factory()
        .on('POST /agent-version-checks', check())
        .on('POST /agents/coder/versions', () => answer(example('agent-version.portal'), 201)),
    );
    expect(screen.getByLabelText('Prompt')).toHaveValue(PROMPT);
    expect(screen.getByLabelText('Model')).toHaveValue('claude-opus-5-5');
    expect(screen.getByLabelText('run_command')).toBeChecked();
    await expectAccessible(container);

    await user.type(screen.getByLabelText('Prompt'), 'Say what you did not do.');
    await user.type(screen.getByLabelText('Why'), 'It hides things');
    await user.click(screen.getByRole('button', { name: 'Check the version' }));

    const review = within(await screen.findByRole('region', { name: 'What will be published as 1.2.1001' }));
    expect(review.getByText('Say what you did not do.')).toBeVisible();
    expect(review.getByText('No setting differs.')).toBeVisible();
    expect(review.getByText(/new work gets 1\.2\.0 until somebody releases it/)).toHaveTextContent(
      'work in progress keeps its version',
    );
    expect(review.queryByText(/A second person must approve it/)).toBeNull();
    expect(fake.count('POST /agents/coder/versions')).toBe(0);
    await expectAccessible(container);

    await user.dblClick(review.getByRole('button', { name: 'Publish' }));
    await loaded('coder');
    // Nothing asks whether to leave: it was published.
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(address()).toBe('/agents/coder');
    expect(fake.sent('POST /agents/coder/versions').map(({ body }) => body)).toEqual([
      {
        base: '1.2.0',
        prompt: `${PROMPT}Say what you did not do.`,
        model: 'claude-opus-5-5',
        effort: 'high',
        tools: ['read_file', 'write_file', 'edit_file', 'run_command'],
        calls: 500,
        contextTokens: 8000,
        reason: 'It hides things',
      },
    ]);
  });

  it('says before publishing that a new tool needs a second person, and names it', async () => {
    const { user } = await form(
      factory().on('POST /agent-version-checks', check('agent-version-check.waits')),
      '/agents/reviewer/new?from=1.1.0',
    );
    await user.click(screen.getByLabelText('write_file'));
    await user.type(screen.getByLabelText('Why'), 'It may fix typing errors');
    await user.click(screen.getByRole('button', { name: 'Check the version' }));
    const notice = await screen.findByText('A second person must approve it');
    expect(notice.closest('p')).toHaveTextContent(/New: write_file\. Until another operator approves it, no run gets it/);
  });

  it('shows a problem at its field and moves there', async () => {
    const { user, fake } = await form(
      factory().on('POST /agent-version-checks', check('agent-version-check.wrong')),
    );
    const calls = screen.getByLabelText('Tool calls that one attempt may make');
    await user.clear(calls);
    await user.type(calls, 'many');
    await user.click(screen.getByRole('button', { name: 'Check the version' }));
    expect(screen.getByText('Write a whole number.')).toBeVisible();
    expect(screen.getByText(/Write why/)).toBeVisible();
    expect(calls).toHaveFocus();
    expect(fake.count('POST /agent-version-checks')).toBe(0);

    await user.clear(calls);
    await user.type(calls, '0');
    await user.type(screen.getByLabelText('Why'), 'why');
    await user.click(screen.getByRole('button', { name: 'Check the version' }));
    expect(await screen.findByText('limits.calls must be a number above zero')).toBeVisible();
    expect(calls).toHaveFocus();
    expect(calls).toHaveAccessibleDescription('limits.calls must be a number above zero');
    expect(calls).toBeInvalid();
    expect(screen.queryByRole('button', { name: 'Publish' })).toBeNull();
  });

  it('does not publish what equals another version', async () => {
    const { user } = await form(
      factory().on('POST /agent-version-checks', check('agent-version-check.equal')),
    );
    await user.type(screen.getByLabelText('Why'), 'why');
    await user.click(screen.getByRole('button', { name: 'Check the version' }));
    expect(await screen.findByText(/It is the same as 1\.2\.0/)).toBeVisible();
    expect(screen.getByRole('button', { name: 'Publish' })).toBeDisabled();
  });

  it('keeps the text when publishing is refused', async () => {
    const { user } = await form(
      factory()
        .on('POST /agent-version-checks', check())
        .on('POST /agents/coder/versions', () => refusal(409, 'coder@1.2.1001 is the same: nothing differs from it')),
    );
    await user.type(screen.getByLabelText('Prompt'), 'More.');
    await user.type(screen.getByLabelText('Why'), 'why');
    await user.click(screen.getByRole('button', { name: 'Check the version' }));
    await user.click(await screen.findByRole('button', { name: 'Publish' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('It was not published. coder@1.2.1001 is the same');
    await user.click(screen.getByRole('button', { name: 'Back to the entries' }));
    expect(screen.getByLabelText('Prompt')).toHaveValue(`${PROMPT}More.`);
    expect(screen.getByLabelText('Why')).toHaveValue('why');
  });

  it('asks before it is left with changes, and not without', async () => {
    const { user, address, router, unmount } = await form(factory());
    await user.type(screen.getByLabelText('Prompt'), 'More.');
    const leaving = new Event('beforeunload', { cancelable: true });
    window.dispatchEvent(leaving);
    expect(leaving.defaultPrevented).toBe(true);

    await user.click(screen.getByRole('link', { name: 'Cancel' }));
    const dialog = within(await screen.findByRole('dialog', { name: 'Leave without publishing?' }));
    await user.click(dialog.getByRole('button', { name: 'Stay here' }));
    expect(screen.queryByRole('dialog')).toBeNull();
    expect(address()).toBe('/agents/coder/new?from=1.2.0');
    expect(screen.getByLabelText('Prompt')).toHaveValue(`${PROMPT}More.`);

    await user.click(screen.getByRole('link', { name: 'Cancel' }));
    await user.click(await screen.findByRole('button', { name: 'Leave and lose it' }));
    await loaded('coder');
    expect(router.state.location.pathname).toBe('/agents/coder');
    unmount();

    const unchanged = await form(factory());
    await unchanged.user.click(screen.getByRole('link', { name: 'Cancel' }));
    await loaded('coder');
  });

  it('offers external tools, says why one is withheld and shows what its server wrote as text', async () => {
    const { container } = await form(factory());
    const offered = screen.getByLabelText('docs__search');
    expect(offered).not.toBeChecked();
    expect(offered).toHaveAccessibleDescription(
      /No run gets it now: It waits for approval.*Searches the <b>handbook<\/b>/,
    );
    expect(container.querySelector('fieldset b')).toBeNull();
    await expectAccessible(container);
  });

  it('is not for auditors', async () => {
    factory('auditor').on('GET /agents/coder', () => answer(example<AgentRole>('agent-role', { mayDecide: false })));
    open('/agents/coder/new?from=1.2.0');
    expect(await screen.findByText('Operators publish versions. You can read them.')).toBeVisible();
    expect(screen.queryByLabelText('Prompt')).toBeNull();
  });
});

describe('agents in what needs the reader', () => {
  it('lists each kind for an operator, among gates and blocked work by how long it waits', async () => {
    const [gate] = example<OpenGate[]>('gates');
    const [waits, fellBack, ready] = example<AgentDecision[]>('agent-decisions');
    factory()
      .dashboard()
      .on('GET /gates', () => answer([{ ...gate, waitingSince: '2026-12-23T12:00:00Z' }]))
      .on('GET /overview', () => {
        const overview = example<{ blocked: { count: number; items: object[] } }>('overview');
        const items = overview.blocked.items.slice(0, 1).map((item) => ({ ...item, since: '2026-12-24T12:00:00Z' }));
        return answer({ ...overview, blocked: { count: 1, items }, campaigns: [] });
      })
      .on('GET /agent-decisions', () => answer([ready, waits, fellBack]));
    open('/');
    await loaded('Dashboard');

    const todos = card('Needs you').getAllByRole('link');
    expect(todos.map((todo) => todo.textContent.replace(/:.*/, ''))).toEqual([
      'Approve or decline an agent version',
      'Look at a canary that fell back',
      'Decide about the change',
      'Release or withdraw a canary',
      'Answer or retry',
    ]);
    expect(todos[0]).toHaveAttribute('href', '/agents/reviewer');
    expect(todos[0]).toHaveTextContent('reviewer 1.1.1000');
    expect(card('Needs you').getByText(/published by bob, with write_file/)).toBeVisible();
    expect(card('Needs you').getByText(/its work cost too much/)).toBeVisible();
    expect(card('Needs you').getByText(/12 work items count/)).toBeVisible();
  });

  it('are there for an operator also while there is no work', async () => {
    factory()
      .on('GET /overview', () =>
        answer({ open: 0, awaitingDecision: 0, stages: [], blocked: { count: 0, items: [] }, iterations: [], campaigns: [] }),
      )
      .on('GET /work-items?limit=1', () => answer({ items: [], next: null }))
      .on('GET /gates', () => answer([]))
      .on('GET /agent-decisions', () => answer(example<AgentDecision[]>('agent-decisions').slice(0, 1)));
    open('/');
    expect(await screen.findByRole('region', { name: 'There is no work yet' })).toBeVisible();
    expect(await screen.findByRole('link', { name: /reviewer 1\.1\.1000/ })).toBeVisible();
  });

  it('name an external tool that waits or changed', async () => {
    factory()
      .dashboard()
      .on('GET /agent-decisions', () => answer(example<AgentDecision[]>('agent-decisions').slice(-1)));
    open('/');
    await loaded('Dashboard');
    const todo = card('Needs you').getByRole('link', { name: /docs__search/ });
    expect(todo).toHaveTextContent('Ask a security approver to read a changed tool: docs__search');
    expect(todo).toHaveAttribute('href', '/agents');
  });

  it('are not asked for by the portal of anybody else', async () => {
    for (const role of ['requester', 'auditor']) {
      const fake = factory(role)
        .dashboard()
        .on('GET /gates', () => answer([]))
        .on('GET /overview', () => answer({ ...example<object>('overview'), blocked: { count: 0, items: [] } }));
      const page = open('/');
      await loaded('Dashboard');
      expect(card('Needs you').getByText('Nothing needs you now.')).toBeVisible();
      expect(fake.count('GET /agent-decisions')).toBe(0);
      page.unmount();
    }
  });

  it('leave the rest of the list in place when they cannot be asked for', async () => {
    factory()
      .dashboard()
      .on('GET /agent-decisions', () => refusal(500, 'Broken'));
    open('/');
    await loaded('Dashboard');
    expect(card('Needs you').getByRole('alert')).toHaveTextContent('This list is not complete. Broken');
    expect(card('Needs you').getByText(/^Decide about the change/)).toBeVisible();
  });

  it('go away when somebody else decided', async () => {
    vi.useFakeTimers();
    let decided = false;
    factory()
      .dashboard()
      .on('GET /agent-decisions', () => answer(decided ? [] : example<AgentDecision[]>('agent-decisions').slice(0, 1)));
    open('/');
    await pass(100);
    expect(card('Needs you').getByText(/reviewer 1\.1\.1000/)).toBeVisible();
    decided = true;
    await pass(5_000);
    expect(card('Needs you').queryByText(/reviewer 1\.1\.1000/)).toBeNull();
  });
});
