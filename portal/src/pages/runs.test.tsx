import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { RunPage, RunStep, RunTrace, Session, StepContent, Task, Usage, WorkItem } from '../api/types';
import { answer, example, expectAccessible, FakeFactory, open, pass, refusal, WORK_ITEM } from '../test/factory';

const RUN = '11111111-2222-3333-4444-555555555555';
const REPLAY = '99999999-8888-7777-6666-555555555555';
const TRACE = `GET /runs/${RUN}/trace`;
const TOOL = 'bbbbbbbb-0000-0000-0000-000000000001';
const TOOL_STEP = `GET /runs/${RUN}/steps/tool/${TOOL}`;

function as(role: string): Session {
  return example<Session>('session', { role });
}

function factory(role = 'operator', trace: Partial<RunTrace> = {}) {
  const fake = new FakeFactory(as(role));
  fake.on(TRACE, () => answer(example<RunTrace>('run-trace', trace)));
  fake.on(`GET /runs/${RUN}/budget`, () => answer(example('run-budget')));
  return fake;
}

async function openRun(search = '') {
  const page = open(`/runs/${RUN}${search}`);
  await screen.findByRole('heading', { level: 1, name: /coder/ });
  return page;
}

function region(name: string | RegExp) {
  return within(screen.getByRole('region', { name }));
}

describe('the list of runs', () => {
  it('keeps the filters and the page in the address, and shows each purpose', async () => {
    const fake = new FakeFactory(as('auditor'));
    const next = example<RunPage>('runs').next ?? '';
    fake.on('GET /runs', () => answer(example('runs')));
    fake.on('GET /runs?purpose=REPLAY', () => answer(example('runs')));
    const last = `/runs?purpose=REPLAY&before=${next}`;
    fake.on(`GET ${last}`, () => answer({ runs: [], next: null }));
    const user = userEvent.setup();
    const page = open('/runs');

    const rows = await waitFor(() => {
      const found = region(/newest first/).getAllByRole('listitem');
      expect(found).toHaveLength(2);
      return found;
    });
    expect(rows[1]).toHaveTextContent('Replay');
    expect(rows[1]).toHaveTextContent('task T1');
    expect(within(rows[0] as HTMLElement).getByRole('link', { name: /coder 1.2.0/ })).toHaveAttribute('href', `/runs/${RUN}`);
    for (const purpose of ['Work', 'Evaluation', 'Proposal of a scope', 'Replay']) {
      expect(within(screen.getByLabelText('Purpose')).getByRole('option', { name: purpose })).toBeInTheDocument();
    }

    await user.selectOptions(screen.getByLabelText('Purpose'), 'Replay');
    await user.click(await screen.findByRole('link', { name: 'Older' }));
    expect(await screen.findByText('No run matches these filters.')).toBeVisible();
    expect(page.address()).toBe(last);
    await expectAccessible(page.container);
  });

  it('is in the navigation of operators and auditors, and of no requester', async () => {
    for (const [role, shown] of [['operator', true], ['auditor', true], ['requester', false]] as const) {
      const fake = new FakeFactory(as(role));
      fake.on('GET /runs', () => answer({ runs: [], next: null }));
      const page = open('/runs');
      await screen.findByRole('heading', { level: 1, name: 'Agent runs' });
      expect(screen.queryByRole('link', { name: 'Agent runs' }) !== null).toBe(shown);
      page.unmount();
    }
  });
});

describe('the runs of a work item', () => {
  const usage = () => example<Usage>('usage');

  it('lead to their traces for those who may follow them, also from tasks', async () => {
    for (const [role, shown] of [['operator', true], ['requester', false]] as const) {
      const planned = example<WorkItem>('work-item.planned');
      const fake = new FakeFactory(as(role)).workItem('planned');
      fake.on(`GET /work-items/${WORK_ITEM}`, () => answer(planned));
      fake.on(`GET /work-items/${WORK_ITEM}/tasks`, () => answer(example<Task[]>('tasks')));
      const page = open(`/work-items/${WORK_ITEM}`);
      await screen.findByRole('region', { name: 'Runs' });
      await waitFor(() => {
        expect(region('Runs').getAllByRole('listitem').length).toBeGreaterThan(0);
      });
      const run = usage().runs[0]?.runId ?? '';
      expect(screen.queryAllByRole('link', { name: run }).length > 0).toBe(shown);
      await waitFor(() => {
        expect(region('Tasks').queryAllByRole('link').length > 0).toBe(shown);
      });
      page.unmount();
    }
  });
});

describe('the page of a run', () => {
  it('shows totals against the budget and the steps of each attempt, and opens nothing by itself', async () => {
    const fake = factory();
    const page = await openRun();

    expect(await screen.findByText(/of \$5\.00/)).toBeVisible();
    expect(screen.getByText(/at least \$0\.02/)).toBeVisible();
    expect(region('Attempt 1').getByText('Its worker was lost')).toBeVisible();
    expect(region('Attempt 2').getAllByRole('button')).toHaveLength(6);
    expect(region('Attempt not known').getAllByRole('button')).toHaveLength(1);
    expect(screen.getByText('No step is selected.')).toBeVisible();
    expect(fake.calls.filter(({ path }) => path.includes('/steps/'))).toEqual([]);
    expect(screen.getByRole('link', { name: REPLAY })).toHaveAttribute('href', `/runs/${REPLAY}`);
    await expectAccessible(page.container);
  });

  it('filters for policy steps only', async () => {
    factory();
    const user = userEvent.setup();
    await openRun();

    await user.click(screen.getByLabelText('Only policy steps'));

    const names = region('Attempt 2').getAllByRole('button').map((button) => button.textContent);
    expect(names).toHaveLength(2);
    expect(names.join(' ')).toContain('write_file');
  });

  it('asks for a step once when it is opened, by the keyboard too, and keeps it selected', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const fake = factory('auditor', { status: 'RUNNING', endedAt: null });
    fake.on(TOOL_STEP, () => answer(example('run-step.tool')));
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    const page = await openRun();

    region('Attempt 2').getByRole('button', { name: /read_file/ }).focus();
    await user.keyboard('{Enter}');

    expect(await screen.findByText(/<script>alert\(1\)<\/script>/)).toBeVisible();
    expect(screen.queryByRole('link', { name: 'link' })).toBeNull();
    expect(screen.getByText(/Only the first .* of 200000 characters/)).toBeVisible();
    expect(page.address()).toBe(`/runs/${RUN}?step=TOOL%3A${TOOL}`);
    // A new step appears, and the selected one stays.
    const more = example<RunTrace>('run-trace', { status: 'RUNNING', endedAt: null });
    const last = more.attempts[1];
    last?.steps.push({ ...(last.steps[2] as RunStep), id: 'late', name: 'run_command' });
    fake.on(TRACE, () => answer(more));
    await pass(6_000);
    expect(region('Attempt 2').getByRole('button', { name: /run_command/ })).toBeVisible();
    expect(region('Attempt 2').getByRole('button', { name: /read_file/ })).toHaveAttribute('aria-pressed', 'true');
    expect(fake.count(TOOL_STEP)).toBe(1);
    await expectAccessible(page.container);
  });

  it('opens the step that the address names', async () => {
    const fake = factory();
    fake.on(TOOL_STEP, () => answer(example('run-step.tool')));
    await openRun(`?step=TOOL:${TOOL}`);

    expect(await screen.findByText('Result')).toBeVisible();
    expect(fake.count(TOOL_STEP)).toBe(1);
  });

  it.each([
    ['run-step.expired', 'The content was deleted after its retention.'],
    ['run-step.omitted', 'The content was left out: content over the limit of 5242880 bytes.'],
    ['run-step.not-sent', 'The content is not recorded: no model call has sent the result yet.'],
  ])('says why content is missing: %s', async (name, words) => {
    factory().on(TOOL_STEP, () => answer(example<StepContent>(name)));
    await openRun(`?step=TOOL:${TOOL}`);

    expect((await screen.findAllByText(words)).length).toBeGreaterThan(0);
  });

  it('shows a model call, a patch, and what needs no content from the list alone', async () => {
    const fake = factory();
    fake.on(`GET /runs/${RUN}/steps/model/aaaaaaaa-0000-0000-0000-000000000002`, () => answer(example('run-step.model')));
    fake.on(`GET /runs/${RUN}/steps/artifact/cccccccc-0000-0000-0000-000000000001`, () =>
      answer(example('run-step.artifact')),
    );
    const user = userEvent.setup();
    await openRun();
    const second = region('Attempt 2');
    const detail = () => region('Selected step');

    await user.click(second.getByRole('button', { name: /Shortened/ }));
    expect(await screen.findByText('You are the Coder agent.')).toBeVisible();
    expect(detail().getByText(/the conversation was shortened/)).toBeVisible();

    await user.click(second.getByRole('button', { name: /change-set/ }));
    expect(await screen.findByRole('list', { name: 'Files of the change' })).toBeVisible();

    const asked = fake.calls.filter(({ path }) => path.includes('/steps/')).length;
    await user.click(second.getByRole('button', { name: /evil.test/ }));
    expect(detail().getByText('Caused by the call of read_file.')).toBeVisible();
    await user.click(second.getByRole('button', { name: /context/ }));
    expect(detail().getByText('AGENTS.md')).toBeVisible();
    expect(fake.calls.filter(({ path }) => path.includes('/steps/'))).toHaveLength(asked);
  });

  it('shows a denied call with its reason', async () => {
    factory().on(`GET /runs/${RUN}/steps/policy/bbbbbbbb-0000-0000-0000-000000000002`, () =>
      answer(example('run-step.not-sent')),
    );
    const user = userEvent.setup();
    await openRun();

    await user.click(region('Attempt 2').getByRole('button', { name: /write_file/ }));

    expect(region('Selected step').getByText(/The rule read-only forbids writing/)).toBeVisible();
  });

  it('stops asking a minute after the run ended', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const fake = factory();
    await openRun();
    const asked = fake.count(TRACE);

    await pass(20_000);

    expect(fake.count(TRACE)).toBe(asked);
  });

  it('shows a trial without a work item, and a run that has no step yet', async () => {
    factory('operator', {
      purpose: 'TRIAL',
      workItemId: null,
      subjectId: REPLAY,
      attempts: [],
      unknownAttempt: [],
      replays: [],
    });
    await openRun();

    expect(screen.getByText(/A trial of an evaluation/)).toBeVisible();
    expect(screen.getByText('No agent has started yet.')).toBeVisible();
    expect(screen.queryByRole('link', { name: /work item/ })).toBeNull();
  });

  it('holds a thousand steps', async () => {
    const trace = example<RunTrace>('run-trace');
    const step = trace.attempts[1]?.steps[2] as RunStep;
    const attempts = [{ ...(trace.attempts[1] as RunTrace['attempts'][number]), steps: Array.from({ length: 1000 }, (_, i) => ({ ...step, id: String(i) })) }];
    factory('operator', { attempts, unknownAttempt: [] });
    await openRun();

    expect(region('Attempt 2').getAllByRole('button')).toHaveLength(1000);
  });
});

describe('what can be done with a run', () => {
  it('downloads the trace once and shows why it was refused', async () => {
    const fake = factory('auditor');
    let answered: (response: Response) => void = () => undefined;
    fake.on(`GET /runs/${RUN}/trace/export`, () => new Promise<Response>((resolve) => (answered = resolve)));
    const user = userEvent.setup();
    await openRun();

    expect(screen.queryByRole('button', { name: 'Replay run' })).toBeNull();
    await user.dblClick(screen.getByRole('button', { name: 'Download trace' }));

    expect(fake.count(`GET /runs/${RUN}/trace/export`)).toBe(1);
    answered(refusal(503, 'The journal is full'));
    expect(await screen.findByText('The journal is full')).toBeVisible();
    expect(screen.getByText('The download is recorded with your name.')).toBeVisible();
  });

  it('replays once, after it said what it costs, and leads to the replay', async () => {
    const fake = factory();
    fake.on(`POST /runs/${RUN}/replays`, () => answer({ runId: REPLAY }, 201));
    fake.on(`GET /runs/${REPLAY}/trace`, () => answer(example('run-trace.replay')));
    fake.on(`GET /runs/${REPLAY}/budget`, () => answer(example('run-budget')));
    const user = userEvent.setup();
    const page = await openRun();

    await user.click(await screen.findByRole('button', { name: 'Replay run' }));
    const dialog = within(screen.getByRole('dialog', { name: 'Replay this run' }));
    expect(dialog.getByText(/up to \$5\.00/)).toBeVisible();
    await user.dblClick(dialog.getByRole('button', { name: 'Replay run' }));

    await waitFor(() => {
      expect(page.address()).toBe(`/runs/${REPLAY}`);
    });
    expect(fake.count(`POST /runs/${RUN}/replays`)).toBe(1);
    expect(await screen.findByRole('link', { name: RUN })).toHaveAttribute('href', `/runs/${RUN}`);
  });

  it('leads to the replay also when a poll shows it before the request is answered', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const fake = factory('operator', { status: 'RUNNING', endedAt: null });
    let answered: (response: Response) => void = () => undefined;
    fake.on(`POST /runs/${RUN}/replays`, () => new Promise<Response>((resolve) => (answered = resolve)));
    fake.on(`GET /runs/${REPLAY}/trace`, () => answer(example('run-trace.replay')));
    fake.on(`GET /runs/${REPLAY}/budget`, () => answer(example('run-budget')));
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    const page = await openRun();
    await user.click(await screen.findByRole('button', { name: 'Replay run' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Replay run' }));

    // The replay is stored, so the trace offers no further one and the button goes away.
    fake.on(TRACE, () => answer(example<RunTrace>('run-trace', { replayUnavailable: 'A replay is waiting' })));
    await pass(6_000);
    answered(answer({ runId: REPLAY }, 201));

    await waitFor(() => {
      expect(page.address()).toBe(`/runs/${REPLAY}`);
    });
  });

  it('shows the reason of a refused replay, and why none is offered', async () => {
    const fake = factory();
    fake.on(`POST /runs/${RUN}/replays`, () => refusal(409, 'Replay x of this run is still waiting or running'));
    const user = userEvent.setup();
    const page = await openRun();
    await user.click(await screen.findByRole('button', { name: 'Replay run' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Replay run' }));
    expect(await screen.findByText('Replay x of this run is still waiting or running')).toBeVisible();
    page.unmount();

    factory('operator', { replayUnavailable: 'It is not recorded from which commit the run started' });
    await openRun();
    expect(screen.queryByRole('button', { name: 'Replay run' })).toBeNull();
    expect(screen.getByText(/No replay: It is not recorded/)).toBeVisible();
  });

  it('stops an unfinished replay once', async () => {
    const fake = factory('operator', {
      purpose: 'REPLAY',
      status: 'RUNNING',
      endedAt: null,
      replayOf: REPLAY,
      workItemId: null,
      replays: [],
      replayUnavailable: 'The run has not ended',
    });
    fake.on(`POST /runs/${RUN}/stop`, () => answer(null, 204));
    const user = userEvent.setup();
    await openRun();

    await user.click(screen.getByRole('button', { name: 'Stop replay' }));
    await user.dblClick(within(screen.getByRole('dialog')).getByRole('button', { name: 'Stop replay' }));

    await waitFor(() => {
      expect(fake.count(`POST /runs/${RUN}/stop`)).toBe(1);
    });
    expect(screen.queryByRole('button', { name: 'Replay run' })).toBeNull();
  });
});
