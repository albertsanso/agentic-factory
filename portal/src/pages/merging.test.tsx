import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { AutomaticMerging, MergeSample, PullRequest, Session } from '../api/types';
import { answer, example, expectAccessible, FakeFactory, open, refusal, WORK_ITEM } from '../test/factory';

const operator = { name: 'olga', role: 'operator', approves: [] };
const guard = { name: 'guard', role: 'operator', approves: ['security'] };

function as(session: Session): FakeFactory {
  return new FakeFactory(session).dashboard();
}

describe('the switch of automatic merging', () => {
  const running = { stopped: false, actor: null, at: null, reason: null };
  const stopped = example<AutomaticMerging>('automatic-merging');

  it('stops it in two steps, and then every page says since when and by whom', async () => {
    const factory = as(operator).on('GET /automatic-merging', () => answer(running));
    factory.on('POST /automatic-merging/stop', () => {
      factory.on('GET /automatic-merging', () => answer(stopped));
      return answer(stopped);
    });
    const user = userEvent.setup();
    const { container } = open('/');

    await user.click(await screen.findByRole('button', { name: 'Stop automatic merging' }));
    const dialog = within(screen.getByRole('dialog'));
    await expectAccessible(container);
    await user.click(dialog.getByRole('button', { name: 'Stop automatic merging' }));

    expect(await screen.findByText('Automatic merging is stopped.')).toBeVisible();
    expect(screen.getByText(/stopped it/)).toHaveTextContent('guard');
    expect(factory.count('POST /automatic-merging/stop')).toBe(1);
    expect(screen.queryByRole('button', { name: 'Lift the stop' })).toBeNull();
    expect(screen.getByText('An operator who is also a security approver can lift the stop.')).toBeVisible();
  });

  it('lets an operator who is a security approver lift it, with a reason', async () => {
    const factory = as(guard).on('GET /automatic-merging', () => answer(stopped));
    factory.on('POST /automatic-merging/resume', () => answer(running));
    const user = userEvent.setup();
    open('/');

    await user.click(await screen.findByRole('button', { name: 'Lift the stop' }));
    const dialog = within(screen.getByRole('dialog'));
    await user.click(dialog.getByRole('button', { name: 'Lift the stop' }));
    expect(factory.count('POST /automatic-merging/resume')).toBe(0);
    await user.type(dialog.getByLabelText('Reason'), 'Looked into it');
    await user.click(dialog.getByRole('button', { name: 'Lift the stop' }));

    await waitFor(() => {
      expect(factory.sent('POST /automatic-merging/resume')[0]?.body).toEqual({ reason: 'Looked into it' });
    });
  });

  it('offers a security approver who requests work the stop, and an auditor and a requester nothing', async () => {
    as({ name: 'lead', role: 'requester', approves: ['security'] }).on('GET /automatic-merging', () => answer(running));
    const first = open('/');
    expect(await screen.findByRole('button', { name: 'Stop automatic merging' })).toBeVisible();
    first.unmount();

    for (const session of [{ name: 'adam', role: 'auditor', approves: [] }, example<Session>('session')]) {
      const factory = as(session).on('GET /automatic-merging', () => answer({ ...running, stopped: true }));
      const page = open('/');
      expect(await screen.findByText('Automatic merging is stopped.')).toBeVisible();
      expect(screen.queryByRole('button', { name: /merging|stop/i })).toBeNull();
      expect(factory.count('GET /automatic-merging')).toBeGreaterThan(0);
      page.unmount();
    }
  });
});

describe('a work item with a pull request', () => {
  const path = `/work-items/${WORK_ITEM}`;

  async function shown(automaticMerge: PullRequest['automaticMerge'], status = 'OPEN') {
    const factory = new FakeFactory().workItem('in-review');
    factory.on(`GET ${path}/pull-request`, () =>
      answer(example<PullRequest>('pull-request.open', { status, automaticMerge })),
    );
    factory.on(`GET ${path}/merge-sample`, () => answer(example('merge-sample')));
    open(path);
    await screen.findByRole('link', { name: /Pull request #/ });
    return factory;
  }

  it('says that people merge where the project does not let the factory', async () => {
    await shown({ state: 'OFF', reasons: [], grounds: null });
    expect(screen.getByText(/people merge it, not the factory/)).toBeVisible();
  });

  it('says what it waits for', async () => {
    await shown({
      state: 'WAITING',
      reasons: [{ code: 'CHECK_WAITING', detail: "The check 'test' still runs" }],
      grounds: null,
    });
    expect(screen.getByText(/the factory merges it once/)).toHaveTextContent("The check 'test' still runs");
  });

  it('shows each reason why a person has to merge, also one that the portal does not know', async () => {
    await shown({
      state: 'HELD',
      reasons: [
        { code: 'FINDINGS', detail: '1 finding of medium severity or higher is open' },
        { code: 'SOMETHING_NEW', detail: 'A reason of a later release' },
      ],
      grounds: null,
    });
    const held = screen.getByText(/a person has to merge it/);
    expect(held).toHaveTextContent('1 finding of medium severity');
    expect(held).toHaveTextContent('A reason of a later release');
  });

  it('says that the factory merged it, on what grounds, and links its review', async () => {
    await shown(
      { state: 'MERGED', reasons: [], grounds: { head: 'h', tier: 0, policyVersion: '1.1.0', checks: ['test'] } },
      'MERGED',
    );
    expect(screen.getByText('Merged by the factory')).toBeVisible();
    expect(screen.getByText(/Tier 0 by the policy 1.1.0/)).toHaveTextContent('test');
    expect(await screen.findByRole('link', { name: 'Waits for its review' })).toBeVisible();
  });

  it('says that a person merged it', async () => {
    await shown({ state: 'OFF', reasons: [], grounds: null }, 'MERGED');
    expect(screen.getByText('Merged by a person')).toBeVisible();
  });
});

describe('the review of a merged change', () => {
  const path = `/work-items/${WORK_ITEM}/merge-sample`;

  function factoryWith(sample: MergeSample): FakeFactory {
    const factory = new FakeFactory().workItem('in-review');
    factory.on(`GET ${path}`, () => answer(sample));
    return factory;
  }

  async function openReview() {
    const page = open(path);
    await screen.findByText(/merged already/);
    return { ...page, user: userEvent.setup() };
  }

  it('records that there is no defect, for the merge that is shown', async () => {
    const factory = factoryWith(example<MergeSample>('merge-sample'));
    factory.on(`POST ${path}`, () => answer(example('merge-sample.decided')));
    const { user, container } = await openReview();
    await expectAccessible(container);

    await user.click(await screen.findByRole('button', { name: 'No defect' }));

    await waitFor(() => {
      expect(factory.sent(`POST ${path}`)[0]?.body).toEqual({ mergeCommit: '8d1e0c4', defect: false });
    });
  });

  it('asks for the description of a defect and sends nothing without it', async () => {
    const factory = factoryWith(example<MergeSample>('merge-sample'));
    const { user } = await openReview();

    await user.click(await screen.findByRole('button', { name: 'There is a defect' }));

    expect(screen.getByText('Describe the defect.')).toBeVisible();
    expect(screen.getByLabelText('The defect, if there is one')).toHaveFocus();
    expect(factory.count(`POST ${path}`)).toBe(0);
  });

  it('shows the decision of somebody who was faster, and not that of the reader', async () => {
    const factory = factoryWith(example<MergeSample>('merge-sample'));
    factory.on(`POST ${path}`, () => {
      factory.on(`GET ${path}`, () => answer(example('merge-sample.decided')));
      return refusal(409, 'This merge was reviewed already');
    });
    const { user } = await openReview();

    await user.click(await screen.findByRole('button', { name: 'No defect' }));

    expect(await screen.findByText(/A defect, found by/)).toHaveTextContent('bob');
    expect(screen.queryByRole('button', { name: 'No defect' })).toBeNull();
  });

  it('tells the requester why they cannot decide', async () => {
    factoryWith(
      example<MergeSample>('merge-sample', {
        decidable: false,
        reason: 'You requested this work, so somebody else reviews it',
      }),
    );
    await openReview();

    expect(await screen.findByText(/somebody else reviews it/)).toBeVisible();
    expect(screen.queryByRole('button', { name: 'No defect' })).toBeNull();
  });

  it('is listed among what needs the reader', async () => {
    const factory = new FakeFactory().dashboard();
    factory.on('GET /overview', () => answer(example('overview.review')));
    open('/');

    expect(await screen.findByRole('link', { name: /Review a merged change: Fix a typo/ })).toHaveAttribute(
      'href',
      path,
    );
  });
});
