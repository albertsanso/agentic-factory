import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Project, ProjectDraft, Projects, Session, WorkflowTemplates } from '../api/types';
import { answer, example, expectAccessible, FakeFactory, open, refusal } from '../test/factory';

const OPERATOR = { name: 'olga', role: 'operator', approves: [] } satisfies Session;
const AUDITOR = { name: 'adam', role: 'auditor', approves: [] } satisfies Session;

/** Knows the projects, people and templates of the examples, and finds nothing wrong with any settings. */
function factoryOf(session: Session): FakeFactory {
  const factory = new FakeFactory(session);
  const all = example<Projects>('projects');
  factory.on('GET /projects', () => answer(session.role === 'operator' ? all : { ...all, setup: null }));
  factory.on('GET /projects/payments', () => answer(example('project')));
  factory.on('GET /people', () => answer(example('people')));
  factory.on('GET /workflow-templates', () => answer(withoutReasons()));
  factory.on('GET /workflow-templates?class=high', () => answer(example('workflow-templates')));
  factory.on('POST /project-checks', () => answer({ problems: [], warnings: [] }));
  return factory;
}

function withoutReasons(): WorkflowTemplates {
  const templates = example<WorkflowTemplates>('workflow-templates');
  return { ...templates, templates: templates.templates.map((t) => ({ ...t, choosable: true, reasons: [] })) };
}

/** A draft at the factory, which keeps what is put there. */
function withDraft(factory: FakeFactory, content: object) {
  const draft = { ...example<ProjectDraft>('project-draft'), content: content as unknown };
  factory.on('GET /project-drafts/shop', () => answer(draft));
  factory.on('PUT /project-drafts/shop', (call) => {
    draft.content = call.body;
    return answer(null, 204);
  });
  factory.on('DELETE /project-drafts/shop', () => answer(null, 204));
  return draft;
}

const COMPLETE = {
  name: 'Shop',
  riskClass: 'high',
  workflow: 'simple@2.0.0',
  repositories: ['my-service'],
  members: ['ann', 'bob', 'carol'],
  approvers: { 'code-owner': ['bob'], security: ['carol'] },
  approvals: {},
  workItemBudget: '12.50',
  runBudget: '',
};

function region(name: string | RegExp) {
  return within(screen.getByRole('region', { name }));
}

describe('the list of projects', () => {
  it('shows a member their projects and nothing to set up', async () => {
    factoryOf(example<Session>('session'));
    const { container } = open('/projects');

    const payments = await screen.findByRole('listitem');
    expect(payments).toHaveTextContent('Payments');
    expect(payments).toHaveTextContent('Risk class high');
    expect(payments).toHaveTextContent('Lacks something');
    expect(screen.queryByRole('link', { name: 'Set up a project' })).toBeNull();
    expect(screen.queryByRole('region', { name: 'Repositories without a project' })).toBeNull();
    await expectAccessible(container);
  });

  it('shows an operator the repositories without a project and the setups that are not finished', async () => {
    factoryOf(OPERATOR);
    const { container } = open('/projects');

    expect(await screen.findByRole('link', { name: 'Go on with shop' })).toHaveAttribute(
      'href',
      '/project-setup?draft=shop',
    );
    expect(region('Repositories without a project').getByText('my-service')).toBeVisible();
    expect(screen.getByRole('link', { name: 'Set up a project' })).toBeVisible();
    await expectAccessible(container);
  });

  it('does not show repositories that cannot be asked for as none', async () => {
    const factory = factoryOf(OPERATOR);
    factory.on('GET /projects', () =>
      answer({ projects: [], setup: { repositoriesWithoutProject: null, drafts: [] } }),
    );
    open('/projects');
    expect(await screen.findByText('They cannot be asked for at the moment.')).toBeVisible();
    expect(screen.getByText('Nobody has set up a project yet.')).toBeVisible();
  });
});

describe('the page of a project', () => {
  it.each([
    ['a member', example<Session>('session'), false],
    ['an operator', OPERATOR, true],
    ['an auditor', AUDITOR, false],
  ])('shows %s its settings and what it lacks', async (_, session, changes) => {
    factoryOf(session);
    const { container } = open('/projects/payments');

    expect(await screen.findByRole('heading', { level: 1, name: 'Payments' })).toBeVisible();
    const settings = region('Settings');
    expect(settings.getByText('code-owner: bob; security: carol')).toBeVisible();
    expect(settings.getByText('code-owner from tier 1, legal from tier 3, security from tier 2')).toBeVisible();
    expect(settings.getByText('$20.00')).toBeVisible();
    expect(region('What the project lacks').getByText(/Nobody approves as 'legal'/)).toBeVisible();
    expect(screen.getByText(/newer version of the workflow, simple@2.1.0/)).toBeVisible();
    expect(screen.queryAllByRole('link', { name: 'Change the project' })).toHaveLength(changes ? 1 : 0);
    await expectAccessible(container);
  });

  it('says that there is none for one that somebody may not see', async () => {
    factoryOf(example<Session>('session')).on('GET /projects/other', () => refusal(404, "There is no project 'other'"));
    open('/projects/other');
    expect(await screen.findByRole('heading', { name: 'There is no such project' })).toBeVisible();
  });
});

describe('setting up a project', () => {
  it('gives a requester no form and says who sets up projects', async () => {
    const factory = factoryOf(example<Session>('session'));
    const { container } = open('/project-setup?draft=shop');
    expect(await screen.findByText(/Operators set up projects/)).toBeVisible();
    expect(screen.queryByRole('textbox')).toBeNull();
    expect(factory.count('GET /people')).toBe(0);
    expect(factory.count('GET /project-drafts/shop')).toBe(0);
    await expectAccessible(container);
  });

  it('begins with the key, and goes on with a setup that somebody has begun', async () => {
    const factory = factoryOf(OPERATOR);
    factory.on('PUT /project-drafts/payments', () => refusal(409, "The project 'payments' exists already"));
    withDraft(factory, COMPLETE);
    const user = userEvent.setup();
    const page = open('/project-setup');
    const key = await screen.findByLabelText('Key');
    await expectAccessible(page.container);

    const begin = await screen.findByRole('button', { name: 'Begin' });
    await waitFor(() => {
      expect(begin).toBeEnabled();
    });
    await user.click(begin);
    expect(await screen.findByText('Give the project a key.')).toBeVisible();
    expect(key).toHaveFocus();
    await user.type(key, 'payments{Enter}');
    expect(await screen.findByText("The project 'payments' exists already")).toBeVisible();

    await user.clear(key);
    await user.type(key, 'shop{Enter}');
    expect(await screen.findByLabelText('Name')).toHaveValue('Shop');
    expect(page.address()).toBe('/project-setup?draft=shop');
    // What was there is not overwritten.
    expect(factory.count('PUT /project-drafts/shop')).toBe(0);
  });

  it('leads through the steps, says what is missing where it belongs, and creates the project once', async () => {
    const factory = factoryOf(OPERATOR);
    withDraft(factory, { step: 0 });
    const needsName = { step: 'basics', message: 'A project needs a name of at most 100 characters' };
    const needsSecurity = { step: 'people', message: "Nobody approves as 'security'" };
    factory.on('POST /project-checks', (call) => {
      const body = call.body as { name: string; approvers: Record<string, string[]> };
      return answer({
        problems: [
          ...(body.name === '' ? [needsName] : []),
          ...(body.approvers.security === undefined ? [needsSecurity] : []),
        ],
        warnings: [],
      });
    });
    let created: (response: Response) => void = () => undefined;
    factory.on('POST /projects', () => new Promise<Response>((resolve) => { created = resolve; }));
    const user = userEvent.setup();
    const page = open('/project-setup?draft=shop');
    const next = async () => { await user.click(screen.getByRole('button', { name: 'Continue' })); };

    // Only what this step lacks, and only after somebody wanted to leave it.
    const name = await screen.findByLabelText('Name');
    await screen.findByLabelText('high');
    expect(screen.queryByText(needsName.message)).toBeNull();
    await expectAccessible(page.container);
    await next();
    expect(await screen.findByText(needsName.message)).toBeVisible();
    expect(screen.queryByText(needsSecurity.message)).toBeNull();
    await user.type(name, 'Shop');
    await user.click(screen.getByLabelText('high'));
    await user.type(screen.getByLabelText('Budget of a work item in US dollars'), '12.50');
    await next();

    // A version that does not fit the class cannot be chosen, and says why.
    expect(await screen.findByRole('heading', { name: 'Step 2 of 5: Workflow template' })).toHaveFocus();
    expect(await screen.findByRole('radio', { name: 'simple@1.0.0' })).toBeDisabled();
    expect(screen.getByText(/requires an approved specification/)).toBeVisible();
    expect(screen.getByText('Its use is not described.')).toBeVisible();
    expect(screen.getByText('after specify: the requester, about the specification; after test: code-owner from tier 2, security from tier 3')).toBeVisible();
    await user.click(screen.getByRole('radio', { name: 'Simple (simple@2.0.0)' }));
    await expectAccessible(page.container);
    await next();

    await screen.findByRole('heading', { name: /Step 3 of 5/ });
    await user.click(await screen.findByRole('checkbox', { name: 'my-service' }));
    for (const member of ['ann', 'bob', 'carol']) {
      await user.click(screen.getByRole('checkbox', { name: member }));
    }
    const owners = within(screen.getByRole('group', { name: 'Approve as code-owner, needed from tier 1' }));
    expect(owners.queryByRole('checkbox', { name: 'ann' })).toBeNull();
    await user.click(owners.getByRole('checkbox', { name: 'bob' }));
    await next();
    expect(await screen.findByText(needsSecurity.message)).toBeVisible();
    await user.click(
      within(screen.getByRole('group', { name: /Approve as security/ })).getByRole('checkbox', { name: 'carol' }),
    );
    await expectAccessible(page.container);
    await next();

    await screen.findByRole('heading', { name: /Step 4 of 5/ });
    await user.click(screen.getByRole('radio', { name: 'Timeboxed iterations' }));
    expect(screen.getByLabelText('Length in weeks')).toHaveValue('2');
    await user.type(screen.getByLabelText('Review time of an iteration in hours'), 'sixty');
    await next();
    expect(await screen.findByText(/Enter only numbers for the iterations/)).toBeVisible();
    for (const [label, value] of [
      ['Review time of an iteration in hours', '60'],
      ['Agent budget of an iteration in US dollars', '800'],
      ['Review time of a work item in minutes', '180'],
    ] as const) {
      await user.clear(screen.getByLabelText(label));
      await user.type(screen.getByLabelText(label), value);
    }
    await expectAccessible(page.container);
    await next();

    await screen.findByRole('heading', { name: /Step 5 of 5/ });
    expect(screen.getByText(/Iterations of 2 weeks with 60 hours of review and \$800 for agents/)).toBeVisible();
    expect(screen.getByText('code-owner: bob; security: carol')).toBeVisible();
    expect(screen.getByText('$12.50')).toBeVisible();
    expect(screen.getByText(/Work that exists stays in the default project/)).toBeVisible();
    const create = screen.getByRole('button', { name: 'Create the project' });
    await waitFor(() => {
      expect(create).toBeEnabled();
    });
    await expectAccessible(page.container);
    await user.dblClick(create);
    await user.click(screen.getByRole('button', { name: /Creat/ }));
    created(answer(example<Project>('project', { key: 'payments' }), 201));

    await waitFor(() => {
      expect(page.address()).toBe('/projects/payments');
    });
    expect(factory.count('POST /projects')).toBe(1);
    expect(factory.sent('POST /projects')[0]?.body).toEqual({
      key: 'shop',
      name: 'Shop',
      riskClass: 'high',
      workflow: 'simple@2.0.0',
      repositories: ['my-service'],
      members: ['ann', 'bob', 'carol'],
      approvers: { 'code-owner': ['bob'], security: ['carol'] },
      approvals: {},
      workItemBudgetUsd: 12.5,
      runBudgetUsd: null,
      iterations: {
        mode: 'timeboxed',
        weeks: 2,
        reviewHours: 60,
        agentBudgetUsd: 800,
        reviewMinutesPerWorkItem: 180,
        costPerWorkItemUsd: null,
      },
    });
  });

  it('marks a step as incomplete only for as long as something is missing in it', async () => {
    const factory = factoryOf(OPERATOR);
    withDraft(factory, { step: 0 });
    factory.on('POST /project-checks', (call) => {
      const { name } = call.body as { name: string };
      return answer({ problems: name === '' ? [{ step: 'basics', message: 'A project needs a name' }] : [], warnings: [] });
    });
    const user = userEvent.setup();
    open('/project-setup?draft=shop');
    await user.click(await screen.findByRole('button', { name: 'Continue' }));
    expect(await screen.findByRole('button', { name: '1. Basics (incomplete)' })).toBeVisible();

    // Quicker than the check that follows the entries.
    await user.type(screen.getByLabelText('Name'), 'Shop');
    await user.click(screen.getByRole('button', { name: 'Continue' }));

    await screen.findByRole('heading', { name: /Step 2 of 5/ });
    expect(await screen.findByRole('button', { name: '1. Basics' })).toBeVisible();
    expect(screen.getByRole('button', { name: '2. Workflow template' })).toBeVisible();
  });

  it('keeps the entries of an interrupted setup, also those of the last moment', async () => {
    const factory = factoryOf(OPERATOR);
    withDraft(factory, { step: 0 });
    const user = userEvent.setup();
    const first = open('/project-setup?draft=shop');
    await user.type(await screen.findByLabelText('Name'), 'Shop');
    await user.click(await screen.findByLabelText('high'));
    first.unmount();
    await waitFor(() => {
      expect(factory.count('PUT /project-drafts/shop')).toBeGreaterThan(0);
    });

    // Another browser.
    open('/project-setup?draft=shop');
    expect(await screen.findByLabelText('Name')).toHaveValue('Shop');
    expect(await screen.findByLabelText('high')).toBeChecked();
    expect(factory.count('POST /projects')).toBe(0);
  });

  it('says when entries could not be kept', async () => {
    const factory = factoryOf(OPERATOR);
    withDraft(factory, { step: 0 });
    factory.on('PUT /project-drafts/shop', () => refusal(413, 'A draft holds at most 64 KB'));
    const user = userEvent.setup();
    open('/project-setup?draft=shop');
    await user.type(await screen.findByLabelText('Name'), 'S');
    expect(await screen.findByText(/A draft holds at most 64 KB/, {}, { timeout: 3_000 })).toBeVisible();
    expect(screen.queryByText('Your entries are kept.')).toBeNull();
  });

  it('names a repository that was taken meanwhile, creates nothing and leads to the step', async () => {
    const factory = factoryOf(OPERATOR);
    withDraft(factory, { ...COMPLETE, step: 4 });
    const taken = "The repository 'my-service' belongs to the project 'other'";
    factory.on('POST /projects', () =>
      answer({ status: 409, detail: taken, problems: [{ step: 'people', message: taken }] }, 409),
    );
    const user = userEvent.setup();
    const page = open('/project-setup?draft=shop');
    const create = await screen.findByRole('button', { name: 'Create the project' });
    await waitFor(() => {
      expect(create).toBeEnabled();
    });
    await user.click(create);

    expect(await screen.findByText(taken)).toBeVisible();
    expect(page.address()).toBe('/project-setup?draft=shop');
    await user.click(screen.getByRole('button', { name: 'Go to step 3, Repositories and people' }));
    expect(await screen.findByRole('heading', { name: /Step 3 of 5/ })).toHaveFocus();
    expect(await screen.findByRole('checkbox', { name: 'my-service' })).toBeChecked();
  });

  it('goes on with a setup from before iterations, which has continuous flow', async () => {
    const factory = factoryOf(OPERATOR);
    // Its review was the fourth step.
    withDraft(factory, { ...COMPLETE, step: 3 });
    const user = userEvent.setup();
    open('/project-setup?draft=shop');
    expect(await screen.findByRole('heading', { name: 'Step 4 of 5: Iterations' })).toBeVisible();
    expect(screen.getByRole('radio', { name: 'Continuous flow' })).toBeChecked();
    expect(screen.queryByLabelText('Length in weeks')).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Continue' }));
    expect(await screen.findByRole('heading', { name: 'Step 5 of 5: Review' })).toBeVisible();
    expect(screen.getByText('Continuous flow')).toBeVisible();
  });

  it('offers only the way to iterate that the template allows, and says why', async () => {
    const factory = factoryOf(OPERATOR);
    withDraft(factory, { ...COMPLETE, step: 3, timeboxed: true });
    const templates = example<WorkflowTemplates>('workflow-templates');
    const governed = (possible: boolean, required: boolean) =>
      answer({
        ...templates,
        templates: templates.templates.map((template) => ({
          ...template,
          iterations: { possible, required, scopeApprovers: ['product-owner'], changeApprovers: [] },
        })),
      });
    factory.on('GET /workflow-templates?class=high', () => governed(true, true));
    const page = open('/project-setup?draft=shop');
    expect(await screen.findByText('simple@2.0.0 requires iterations.')).toBeVisible();
    expect(screen.getByRole('radio', { name: 'Continuous flow' })).toBeDisabled();
    expect(screen.getByText(/once its scope is approved by product-owner/)).toBeVisible();
    page.unmount();

    withDraft(factory, { ...COMPLETE, step: 3 });
    factory.on('GET /workflow-templates?class=high', () => governed(false, false));
    open('/project-setup?draft=shop');
    expect(await screen.findByText(/writes no specification/)).toBeVisible();
    expect(screen.getByRole('radio', { name: 'Timeboxed iterations' })).toBeDisabled();
  });

  it('says what to activate when the policy has no risk classes', async () => {
    const factory = factoryOf(OPERATOR);
    withDraft(factory, { step: 0 });
    factory.on('GET /workflow-templates', () =>
      answer({ ...withoutReasons(), policy: '1.0.0', riskClasses: [], policiesWithClasses: ['1.1.0'] }),
    );
    open('/project-setup?draft=shop');
    expect(await screen.findByText(/must first activate a version that has some, such as 1.1.0/)).toBeVisible();
    expect(screen.queryByRole('radio')).toBeNull();
  });

  it('refuses a budget that is no amount before it is sent', async () => {
    const factory = factoryOf(OPERATOR);
    withDraft(factory, { ...COMPLETE, workItemBudget: 'twelve' });
    const user = userEvent.setup();
    open('/project-setup?draft=shop');
    await screen.findByLabelText('Name');
    await user.click(screen.getByRole('button', { name: 'Continue' }));
    expect(await screen.findByText(/A budget must be an amount/)).toBeVisible();
    expect(screen.getByRole('heading', { name: /Step 1 of 5/ })).toBeVisible();
  });

  it('is discarded only after it was asked again', async () => {
    const factory = factoryOf(OPERATOR);
    withDraft(factory, COMPLETE);
    const user = userEvent.setup();
    const page = open('/project-setup?draft=shop');
    await user.click(await screen.findByRole('button', { name: 'Discard this setup' }));
    expect(factory.count('DELETE /project-drafts/shop')).toBe(0);
    await user.click(screen.getByRole('button', { name: 'Discard all entries' }));
    await waitFor(() => {
      expect(page.address()).toBe('/projects');
    });
    expect(factory.count('DELETE /project-drafts/shop')).toBe(1);
  });
});

describe('changing a project', () => {
  async function openChange(factory: FakeFactory) {
    const page = open('/projects/payments/change');
    await screen.findByLabelText('Name');
    await screen.findByRole('checkbox', { name: 'ann' });
    await screen.findByLabelText('high');
    return { ...page, factory, user: userEvent.setup() };
  }

  it('shows the difference before it is saved, and saves all settings with the revision', async () => {
    const { factory, user, container, address } = await openChange(factoryOf(OPERATOR));
    factory.on('PUT /projects/payments', () => answer(example('project')));
    await expectAccessible(container);
    const members = within(screen.getByRole('group', { name: 'Members' }));
    await user.click(members.getByRole('checkbox', { name: 'carol' }));
    await user.clear(screen.getByLabelText('Budget of a work item in US dollars'));
    await user.click(screen.getByRole('button', { name: 'Review the change' }));

    const rows = within(await screen.findByRole('table')).getAllByRole('row').slice(1);
    expect(rows.map((row) => row.textContent)).toEqual([
      'Membersann, bob, carolann, bob',
      'Approverscode-owner: bob; security: carolcode-owner: bob',
      'Budget of a work item$20.00Not set',
    ]);
    expect(factory.count('PUT /projects/payments')).toBe(0);
    await expectAccessible(container);
    const save = screen.getByRole('button', { name: 'Save the change' });
    await waitFor(() => {
      expect(save).toBeEnabled();
    });
    await user.dblClick(save);

    await waitFor(() => {
      expect(address()).toBe('/projects/payments');
    });
    expect(factory.sent('PUT /projects/payments').map((call) => call.body)).toEqual([
      {
        key: 'payments',
        revision: 3,
        name: 'Payments',
        riskClass: 'high',
        workflow: 'simple@2.0.0',
        repositories: ['billing'],
        members: ['ann', 'bob'],
        approvers: { 'code-owner': ['bob'] },
        approvals: { legal: 3 },
        workItemBudgetUsd: null,
        runBudgetUsd: 4,
        iterations: example<Project>('project').iterations,
      },
    ]);
  });

  it('allows automatic merging, says what it means, and sends it', async () => {
    const { factory, user, container } = await openChange(factoryOf(OPERATOR));
    factory.on('PUT /projects/payments', () => answer(example('project')));
    const means = screen.getByRole('checkbox', { name: 'Let the factory merge low-risk changes by itself' });
    means.focus();
    await user.keyboard(' ');
    expect(screen.getByText(/documentation and tests/)).toBeVisible();
    await user.selectOptions(screen.getByLabelText('Highest tier that merges'), '1');
    expect(screen.getByText(/rates nothing tier 1/)).toBeVisible();
    await expectAccessible(container);
    await user.click(screen.getByRole('button', { name: 'Review the change' }));

    const rows = within(await screen.findByRole('table')).getAllByRole('row').slice(1);
    expect(rows.map((row) => row.textContent)).toContain(
      'Merges without a personNot setUp to tier 1, 100 % reviewed afterwards',
    );
    const save = screen.getByRole('button', { name: 'Save the change' });
    await waitFor(() => {
      expect(save).toBeEnabled();
    });
    await user.click(save);

    await waitFor(() => {
      expect(factory.sent('PUT /projects/payments')[0]?.body).toMatchObject({
        automaticMerge: { enabled: true, highestTier: 1, reviewShare: 100 },
      });
    });
  });

  it('shows why merging is refused without the role security, and which repository cannot take part', async () => {
    const { factory, user } = await openChange(factoryOf(OPERATOR));
    const detail = "Allowing automatic merging needs an operator who also has the approver role 'security'";
    const warning = "Nothing in the repository 'billing' merges without a person: it names no checks that count";
    factory.on('POST /project-checks', () =>
      answer({ problems: [], warnings: [{ step: 'people', message: warning }] }),
    );
    factory.on('PUT /projects/payments', () => refusal(403, detail));
    await user.click(screen.getByRole('checkbox', { name: 'Let the factory merge low-risk changes by itself' }));
    await user.click(screen.getByRole('button', { name: 'Review the change' }));
    expect(await screen.findByText(warning)).toBeVisible();
    const save = screen.getByRole('button', { name: 'Save the change' });
    await waitFor(() => {
      expect(save).toBeEnabled();
    });
    await user.click(save);

    expect(await screen.findByText(detail)).toBeVisible();
  });

  it('says when somebody else was faster and loads the project again', async () => {
    const { factory, user } = await openChange(factoryOf(OPERATOR));
    const detail = "Somebody changed the project 'payments' after you had read it: read it again";
    factory.on('PUT /projects/payments', () => refusal(409, detail));
    await user.type(screen.getByLabelText('Name'), ' and refunds');
    await user.click(screen.getByRole('button', { name: 'Review the change' }));
    const save = await screen.findByRole('button', { name: 'Save the change' });
    await waitFor(() => {
      expect(save).toBeEnabled();
    });
    factory.on('GET /projects/payments', () => answer(example<Project>('project', { revision: 4, name: 'Money' })));
    await user.click(save);

    expect(await screen.findByText(detail)).toBeVisible();
    await user.click(await screen.findByRole('button', { name: /load the project again/ }));
    await waitFor(() => {
      expect(screen.getByLabelText('Name')).toHaveValue('Money');
    });
  });

  it('shows an operator without the role security why a change is refused, and keeps the entries', async () => {
    const { factory, user } = await openChange(factoryOf(OPERATOR));
    const detail = "Changing the risk class of a project needs an operator who also has the approver role 'security'";
    factory.on('PUT /projects/payments', () => refusal(403, detail));
    factory.on('GET /workflow-templates?class=low', () => answer(withoutReasons()));
    await user.click(screen.getByLabelText('low'));
    await user.click(screen.getByRole('button', { name: 'Review the change' }));
    const save = await screen.findByRole('button', { name: 'Save the change' });
    await waitFor(() => {
      expect(save).toBeEnabled();
    });
    await user.click(save);
    expect(await screen.findByText(detail)).toBeVisible();
    await user.click(screen.getByRole('button', { name: 'Back to the entries' }));
    expect(await screen.findByLabelText('low')).toBeChecked();
  });

  it('gives those who are no operators no form', async () => {
    const factory = factoryOf(AUDITOR);
    open('/projects/payments/change');
    expect(await screen.findByText(/Operators change projects/)).toBeVisible();
    expect(factory.count('GET /people')).toBe(0);
  });
});

describe('an intent to a project with iterations', () => {
  async function form(required: boolean) {
    const factory = factoryOf(example<Session>('session'));
    const templates = example<WorkflowTemplates>('workflow-templates');
    const [first] = templates.templates;
    factory.on('GET /workflow-templates', () =>
      answer({
        ...templates,
        templates: [
          {
            ...first,
            workflow: 'simple@2.0.0',
            iterations: { possible: true, required, scopeApprovers: [], changeApprovers: [] },
          },
        ],
      }),
    );
    factory.on('POST /intents', () => answer(example('work-item.running'), 202));
    const user = userEvent.setup();
    const page = open('/new');
    await screen.findByRole('option', { name: 'billing' });
    await user.selectOptions(screen.getByLabelText('Repository'), 'billing');
    await user.type(screen.getByLabelText('What should change?'), 'Fix it');
    const reason = await screen.findByLabelText('Why can it not wait for the next iteration?');
    return { factory, user, page, reason };
  }

  it('asks for a reason where iterations are required, and sends it', async () => {
    const { factory, user, page, reason } = await form(true);
    await waitFor(() => {
      expect(screen.queryByText(/Optional/)).toBeNull();
    });
    await user.click(screen.getByRole('button', { name: 'Submit' }));
    expect(screen.getByText('This project needs a reason.')).toBeVisible();
    expect(reason).toHaveFocus();
    await expectAccessible(page.container);
    await user.type(reason, 'The shop is down');
    await user.click(screen.getByRole('button', { name: 'Submit' }));
    await waitFor(() => {
      expect(factory.sent('POST /intents')[0]?.body).toEqual({
        repository: 'billing',
        text: 'Fix it',
        urgentReason: 'The shop is down',
      });
    });
  });

  it('sends none where it is optional and left out', async () => {
    const { factory, user } = await form(false);
    await user.click(screen.getByRole('button', { name: 'Submit' }));
    await waitFor(() => {
      expect(factory.sent('POST /intents')[0]?.body).toEqual({ repository: 'billing', text: 'Fix it' });
    });
  });
});

describe('work items', () => {
  it('are filtered by project, and shown with it', async () => {
    const factory = factoryOf(example<Session>('session'));
    factory.on('GET /work-items', () => answer(example('work-items')));
    factory.on('GET /work-items?project=payments', () => answer(example('work-items')));
    const user = userEvent.setup();
    const page = open('/work-items');
    await screen.findByText('Add a health check');
    const [first, second] = region(/newest first/).getAllByRole('listitem');
    expect(first).toHaveTextContent('Default project');
    expect(second).toHaveTextContent('Project payments');
    await user.selectOptions(screen.getByLabelText('Project'), await screen.findByRole('option', { name: 'Project payments' }));
    expect(page.address()).toBe('/work-items?project=payments');
  });

  it('of a project of others are an empty list that says nothing about it', async () => {
    factoryOf(example<Session>('session')).on('GET /work-items?project=secret', () => answer({ items: [], next: null }));
    open('/work-items?project=secret');
    expect(await screen.findByText('No work item matches these filters.')).toBeVisible();
  });
});
