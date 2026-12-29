import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { Gate, Specification } from '../api/types';
import rejections from '../../../asf-governance/asf-governance-core/src/main/java/dev/asf/governance/core/GateRejection.java?raw';
import {
  answer, changeAnswer, DIGEST, example, expectAccessible, FakeFactory, GATE, open, pass, refusal, WORK_ITEM,
} from '../test/factory';

const PATCH = `diff --git a/src/A.java b/src/A.java
index 1..2 100644
--- a/src/A.java
+++ b/src/A.java
@@ -1,2 +1,2 @@
 class A {
-  old
+  new
diff --git a/src/B.java b/src/B.java
new file mode 100644
--- /dev/null
+++ b/src/B.java
@@ -0,0 +1 @@
+class B {}
`;

function gateOf(changes: Partial<Gate> = {}, change: () => Response = () => changeAnswer(PATCH)) {
  const factory = new FakeFactory().workItem('awaiting-approval');
  factory.on(`GET /gates/${GATE}`, () => answer(example('gate.open', changes)));
  factory.on(`GET /work-items/${WORK_ITEM}/changes`, change);
  return factory;
}

const buttons = () => screen.queryAllByRole('button', { name: /^(Approve|Request changes)/ });
const decision = () => screen.findByRole('region', { name: 'Your decision' });

describe('the list of approvals', () => {
  it('shows what waits, and drops what somebody else decided', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true, now: new Date('2026-12-15T12:31:00Z') });
    const factory = new FakeFactory();
    const page = open('/approvals');

    const gate = within(await screen.findByRole('region', { name: 'Waiting for you' })).getByRole('listitem');
    expect(gate).toHaveTextContent('Validate the IBAN checksum in the payment form');
    expect(gate).toHaveTextContent('my-service · Default project · after the stage security · needs code-owner and security');
    expect(gate).toHaveTextContent('Tier 3');
    expect(gate).toHaveTextContent('waiting for 3 h');
    await expectAccessible(page.container);

    factory.on('GET /gates', () => answer([]));
    await pass(5_000);
    expect(screen.getByText('Nothing waits for your decision.')).toBeVisible();
    expect(screen.queryByText(/1 waits/)).toBeNull();
  });
});

describe('the page of a gate', () => {
  it('shows the change, findings, evidence, risk and authors before the decision', async () => {
    gateOf();
    const page = open(`/approvals/${GATE}`);
    await decision();
    await screen.findByText('A credential in the change');

    const regions = screen.getAllByRole('region').map((region) => region.getAttribute('aria-labelledby') === null ? '' : within(region).getAllByRole('heading')[0]?.textContent).filter((name) => name !== '');
    expect(regions).toEqual([
      'What was asked for',
      'Change',
      'Open findings',
      'Evidence when the approval was asked for',
      'Why tier 3',
      'Who wrote the change',
      'Decisions',
      'Your decision',
    ]);
    expect(screen.getByText('old')).toHaveClass('diff-code-delete');
    expect(screen.getByText('Lower case letters are refused')).toBeVisible();
    // Accepted, so no longer open.
    expect(screen.queryByText('A test was removed')).toBeNull();
    expect(screen.getByText('Only agents.')).toBeVisible();
    await expectAccessible(page.container);
  });

  it('offers no decision before the change is shown', async () => {
    let load: (response: Response) => void = () => undefined;
    const factory = gateOf();
    factory.on(`GET /work-items/${WORK_ITEM}/changes`, () => new Promise((resolve) => { load = resolve; }));
    open(`/approvals/${GATE}`);
    expect(await decision()).toHaveTextContent('You can decide once the change is shown');
    expect(buttons()).toHaveLength(0);

    load(changeAnswer(PATCH));
    await waitFor(() => {
      expect(buttons()).toHaveLength(2);
    });
  });

  it.each([
    ['another digest', () => changeAnswer(PATCH, 'f'.repeat(64)), /not the one that this approval is about/],
    ['no digest', () => changeAnswer(PATCH, null), /not the one that this approval is about/],
    ['a patch that cannot be read', () => changeAnswer(`${PATCH}?`), /cannot be shown.*Line 15/],
    ['no answer', () => refusal(500, 'broken'), /cannot be loaded/],
  ])('offers no decision with %s, but the download', async (_, change, message) => {
    gateOf({}, change);
    open(`/approvals/${GATE}`);
    expect(await screen.findByText(message)).toBeVisible();
    expect(buttons()).toHaveLength(0);
    expect(screen.queryByText('class B {}')).toBeNull();
    expect(screen.getByRole('link', { name: 'Download the change' })).toBeVisible();
  });

  it('decides about the change that is shown, names the second role, and sends an approval once', async () => {
    const factory = gateOf();
    factory.on(`POST /gates/${GATE}/approve`, () => {
      factory.on(`GET /gates/${GATE}`, () => answer(example('gate.half-approved')));
      return answer(example('gate.half-approved'));
    });
    open(`/approvals/${GATE}`);
    const approve = await screen.findByRole('button', { name: 'Approve as code-owner' });
    expect(await decision()).toHaveTextContent('security must approve too: the work goes on only after that');
    approve.click();
    approve.click();

    expect(await screen.findByText(/You have already approved this gate/)).toBeVisible();
    expect(buttons()).toHaveLength(0);
    expect(factory.sent(`POST /gates/${GATE}/approve`).map((call) => call.body)).toEqual([
      { role: 'code-owner', change: DIGEST },
    ]);
  });

  it('says when an approval is the last one, and lets a person with two roles choose', async () => {
    const factory = gateOf({ decidable: { roles: ['code-owner', 'security'], reason: null } });
    factory.on(`POST /gates/${GATE}/approve`, () => answer(example('gate.half-approved')));
    open(`/approvals/${GATE}`);
    const user = userEvent.setup();
    await user.selectOptions(await screen.findByLabelText('Decide as'), 'security');
    expect(await decision()).toHaveTextContent('code-owner must approve too');
    await user.click(screen.getByRole('button', { name: 'Approve as security' }));
    expect(factory.sent(`POST /gates/${GATE}/approve`)[0]?.body).toMatchObject({ role: 'security' });
  });

  it('sends no request for changes without a comment, and moves the focus to it', async () => {
    const factory = gateOf({ missingRoles: ['code-owner'] });
    factory.on(`POST /gates/${GATE}/request-changes`, () => answer(example('gate.changes-requested')));
    open(`/approvals/${GATE}`);
    const user = userEvent.setup();
    const request = await screen.findByRole('button', { name: 'Request changes as code-owner' });
    expect(await decision()).toHaveTextContent('This is the last approval that is missing');

    await user.click(request);
    const comment = screen.getByLabelText('Comment');
    expect(comment).toHaveFocus();
    expect(comment).toBeInvalid();
    expect(screen.getByText(/Say what should change/)).toBeVisible();
    expect(factory.calls.filter((call) => call.method === 'POST')).toHaveLength(0);

    await user.type(comment, 'Reject spaces too');
    await user.click(request);
    expect(factory.sent(`POST /gates/${GATE}/request-changes`)[0]?.body).toEqual({
      role: 'code-owner',
      change: DIGEST,
      comment: 'Reject spaces too',
    });
  });

  const messages = [...rejections.matchAll(/^ {4}([A-Z_]+)\(((?:"[^"]*"[\s+]*)+)\)/gm)].map(([, name, text]) => [
    name,
    (text ?? '').replace(/"\s*\+\s*"/g, '').replace(/"/g, '').trim(),
  ]);

  it('knows every reason of the server', () => {
    expect(messages.map(([name]) => name)).toContain('UNKNOWN_LOGIN');
    expect(messages).toHaveLength(12);
    expect(messages.map(([name]) => name)).toContain('ONLY_REQUESTER');
  });

  it.each(messages)('shows the reason %s in place of the buttons', async (_, reason) => {
    gateOf({ decidable: { roles: [], reason: reason ?? '' } });
    open(`/approvals/${GATE}`);
    await screen.findByText('class B {}');
    expect(await decision()).toHaveTextContent(reason ?? '');
    expect(buttons()).toHaveLength(0);
    expect(screen.queryByRole('textbox')).toBeNull();
  });

  it('shows why a decision was refused', async () => {
    const factory = gateOf();
    factory.on(`POST /gates/${GATE}/approve`, () => refusal(409, 'The gate is already decided or withdrawn'));
    open(`/approvals/${GATE}`);
    await userEvent.setup().click(await screen.findByRole('button', { name: 'Approve as code-owner' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Your decision was not accepted. The gate is already decided or withdrawn',
    );
  });

  it('keeps the open files, the place and the comment while it polls, and loads the change once', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const factory = gateOf();
    open(`/approvals/${GATE}`);
    const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
    await user.click(await screen.findByRole('button', { name: /A\.java/ }));
    expect(screen.queryByText('class A {')).toBeNull();
    const comment = screen.getByLabelText('Comment');
    await user.type(comment, 'Half a sen');
    const place = screen.getByRole('region', { name: 'Lines of src/B.java' });
    place.scrollLeft = 40;
    const polls = factory.count(`GET /gates/${GATE}`);

    factory.on(`GET /gates/${GATE}`, () =>
      answer(example('gate.open', { missingRoles: ['code-owner'], decisions: example<Gate>('gate.changes-requested').decisions })));
    await pass(20_000);

    expect(factory.count(`GET /gates/${GATE}`)).toBeGreaterThanOrEqual(polls + 3);
    expect(factory.count(`GET /work-items/${WORK_ITEM}/changes`)).toBe(1);
    expect(screen.queryByText('class A {')).toBeNull();
    expect(screen.getByText('class B {}')).toBeVisible();
    expect(comment).toBeInTheDocument();
    expect(comment).toHaveValue('Half a sen');
    expect(comment).toHaveFocus();
    expect(place).toBeInTheDocument();
    expect(place.scrollLeft).toBe(40);
  });
});

const SPECIFICATIONS = `GET /work-items/${WORK_ITEM}/specifications`;

function specificationGate(changes: Partial<Gate> = {}, versions: () => Response = () => answer(example('specifications.written'))) {
  const factory = new FakeFactory().workItem('specified');
  factory.on(`GET /gates/${GATE}`, () => answer(example('gate.specification', changes)));
  factory.on(`GET /work-items/${WORK_ITEM}/gates`, () =>
    answer([example('gate.specification'), example('gate.specification-returned')]));
  factory.on(SPECIFICATIONS, versions);
  return factory;
}

function card(name: string | RegExp) {
  return within(screen.getByRole('region', { name }));
}

describe('the page of a gate about a specification', () => {
  it('shows the first version next to the words of the requester', async () => {
    const [first] = example<Specification[]>('specifications.written');
    const factory = specificationGate({ change: first?.change ?? '', openedAt: '2026-12-15T09:12:01Z' }, () => answer([first]));
    const page = open(`/approvals/${GATE}`);
    await decision();
    await screen.findByRole('region', { name: 'Specification, version 1' });

    expect(card('What was asked for').getByText(/Validate the IBAN checksum/)).toBeVisible();
    expect(card('What was asked for').getByText('By ann')).toBeVisible();
    const shown = card('Specification, version 1');
    expect(shown.getByText(/The payment form refuses an IBAN/)).toBeVisible();
    expect(shown.getByText('In the words of the agent “analyst”')).toBeVisible();
    expect(shown.getByText('The message names the country.')).toBeVisible();
    expect(shown.getByText('Spaces in the number are allowed.')).toBeVisible();
    expect(shown.getByText('Look at this')).toBeVisible();
    expect(shown.queryByText('Added')).toBeNull();
    expect(screen.queryByRole('region', { name: 'What was to change' })).toBeNull();
    // Nothing about code, which there is none of.
    for (const name of ['Change', 'Open findings', 'Who wrote the change']) {
      expect(screen.queryByRole('region', { name })).toBeNull();
    }
    expect(screen.queryByText('Tier 0')).toBeNull();
    expect(factory.count(`GET /work-items/${WORK_ITEM}/changes`)).toBe(0);
    expect(await decision()).toHaveTextContent('After your approval the agents write the code from this version');
    await expectAccessible(page.container);
  });

  it('shows the earlier comment and what changed since the version before', async () => {
    specificationGate();
    const page = open(`/approvals/${GATE}`);
    await screen.findByRole('region', { name: 'Specification, version 2' });
    await screen.findByRole('region', { name: 'What was to change' });

    expect(card('What was to change').getByText('Accept lower case too')).toBeVisible();
    const criteria = card('Specification, version 2').getAllByRole('listitem').map((item) => item.textContent);
    expect(criteria.slice(0, 4)).toEqual([
      'AC-1ChangedAn IBAN with a wrong checksum is refused with a message at the field.Before: An IBAN with a wrong checksum is refused.',
      'AC-3An IBAN without spaces is accepted.',
      'AC-4AddedLower case letters are accepted.',
      'AC-2RemovedThe message names the country.',
    ]);
    await expectAccessible(page.container);
  });

  it('says so when the next version has the same criteria', async () => {
    const [first, second] = example<Specification[]>('specifications.written');
    specificationGate({}, () => answer([first, { ...second, criteria: first?.criteria }]));
    open(`/approvals/${GATE}`);
    expect(await screen.findByText('The criteria are those of the version before.')).toBeVisible();
  });

  it('decides about the version that it shows', async () => {
    const factory = specificationGate();
    factory.on(`POST /gates/${GATE}/approve`, () => answer(example('gate.specification')));
    factory.on(`POST /gates/${GATE}/request-changes`, () => answer(example('gate.specification')));
    open(`/approvals/${GATE}`);
    const user = userEvent.setup();
    await user.click(await screen.findByRole('button', { name: 'Request changes as requester' }));
    expect(screen.getByLabelText('Comment')).toHaveFocus();
    await user.type(screen.getByLabelText('Comment'), 'Name the country');
    await user.click(screen.getByRole('button', { name: 'Request changes as requester' }));
    await user.click(await screen.findByRole('button', { name: 'Approve as requester' }));

    const change = '2'.repeat(64);
    expect(factory.sent(`POST /gates/${GATE}/request-changes`)[0]?.body).toEqual({
      role: 'requester', change, comment: 'Name the country',
    });
    expect(factory.sent(`POST /gates/${GATE}/approve`)[0]?.body).toEqual({ role: 'requester', change });
  });

  it.each([
    ['no answer', () => refusal(500, 'broken'), /cannot be loaded, so there is nothing to decide yet/],
    ['no version', () => answer([]), /not the one that this approval is about/],
    ['another version', () => answer(example<Specification[]>('specifications.written').slice(0, 1)), /not the one that this approval is about/],
  ])('offers no decision with %s', async (_, versions, message) => {
    specificationGate({}, versions);
    open(`/approvals/${GATE}`);
    expect(await screen.findByText(message)).toBeVisible();
    expect(await decision()).toHaveTextContent('You can decide once the specification is shown');
    expect(buttons()).toHaveLength(0);
    expect(screen.queryByText('An IBAN without spaces is accepted.')).toBeNull();
  });

  it('tells everybody else that only the requester can', async () => {
    const reason = 'Only the person who requested this work can decide about its specification';
    specificationGate({ decidable: { roles: [], reason } });
    open(`/approvals/${GATE}`);
    await screen.findByRole('region', { name: 'Specification, version 2' });
    expect(await decision()).toHaveTextContent(reason);
    expect(buttons()).toHaveLength(0);
  });

  it('marks it in the list, where it has no tier to show', async () => {
    const factory = new FakeFactory();
    factory.on('GET /gates', () => {
      const [gate] = example<object[]>('gates');
      return answer([{ ...gate, subject: 'SPECIFICATION', stage: 'specify', tier: 0, missingRoles: ['requester'] }]);
    });
    open('/approvals');
    const item = await within(await screen.findByRole('region', { name: 'Waiting for you' })).findByRole('listitem');
    expect(item).toHaveTextContent('Specification');
    expect(item).toHaveTextContent('needs requester');
    expect(item).not.toHaveTextContent('Tier');
  });
});

describe('a gate that needs signatures', () => {
  const signing = () => gateOf({ needsSignature: true });
  const sign = () => screen.findByRole('button', { name: 'Sign and approve as code-owner' });

  it('says what is signed, asks for the password and sends the confirmation with the decision', async () => {
    const factory = signing();
    factory.on('POST /signatures', () => answer({ signature: 'asfc_once' }));
    factory.on(`POST /gates/${GATE}/approve`, () => answer(example('gate.half-approved')));
    const user = userEvent.setup();
    const page = open(`/approvals/${GATE}`);
    const button = await sign();
    expect(screen.getByText(/You sign: “I approve this change as code-owner”/)).toBeVisible();
    await expectAccessible(page.container);

    await user.click(button);
    expect(screen.getByLabelText('Your password')).toHaveFocus();
    expect(factory.count('POST /signatures')).toBe(0);
    await user.keyboard('correct horse');
    await user.click(button);

    await waitFor(() => expect(factory.count(`POST /gates/${GATE}/approve`)).toBe(1));
    expect(factory.sent('POST /signatures')[0]?.body).toEqual({
      password: 'correct horse',
      subject: `gate:${GATE}`,
      digest: DIGEST,
    });
    expect(factory.sent(`POST /gates/${GATE}/approve`)[0]?.body).toEqual({
      role: 'code-owner',
      change: DIGEST,
      signature: 'asfc_once',
    });
  });

  it('decides nothing for a wrong password, and keeps the comment', async () => {
    const factory = signing();
    factory.on('POST /signatures', () => refusal(403, 'The password is wrong'));
    const user = userEvent.setup();
    open(`/approvals/${GATE}`);
    const button = await sign();
    await user.type(screen.getByLabelText('Comment'), 'Looks right');
    await user.type(screen.getByLabelText('Your password'), 'wrong');

    await user.click(button);

    expect(await screen.findByRole('alert')).toHaveTextContent('The password is wrong');
    expect(factory.count(`POST /gates/${GATE}/approve`)).toBe(0);
    expect(screen.getByLabelText('Comment')).toHaveValue('Looks right');
    expect(screen.getByLabelText('Your password')).toHaveValue('');
  });

  it('requests changes without a password', async () => {
    const factory = signing();
    factory.on(`POST /gates/${GATE}/request-changes`, () => answer(example('gate.changes-requested')));
    const user = userEvent.setup();
    open(`/approvals/${GATE}`);
    await sign();
    await user.type(screen.getByLabelText('Comment'), 'Not yet');

    await user.click(screen.getByRole('button', { name: 'Request changes as code-owner' }));

    await waitFor(() => expect(factory.count(`POST /gates/${GATE}/request-changes`)).toBe(1));
    expect(factory.count('POST /signatures')).toBe(0);
  });

  it('shows the signature of a decision with name and role', async () => {
    gateOf({ needsSignature: true, decisions: example<Gate>('gate.half-approved').decisions });
    open(`/approvals/${GATE}`);

    expect(await screen.findByText(/Signed: “I approve this change as/)).toBeVisible();
  });
});
