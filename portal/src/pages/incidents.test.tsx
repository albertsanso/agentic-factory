import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Incident } from '../api/types';
import { answer, example, expectAccessible, FakeFactory, GATE, open, refusal, WORK_ITEM } from '../test/factory';

const ID = '8a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d';

function incidentOf(name: string, changes: Partial<Incident> = {}) {
  const factory = new FakeFactory();
  factory.on(`GET /incidents/${ID}`, () => answer(example<Incident>(`incident.${name}`, changes)));
  return factory;
}

const card = (name: string) => within(screen.getByRole('region', { name }));

async function page() {
  const view = open(`/incidents/${ID}`);
  await screen.findByRole('heading', { level: 1, name: 'ErrorRateHigh' });
  return view;
}

describe('the list of incidents', () => {
  it('shows each with its state, and is reached from the navigation', async () => {
    const factory = new FakeFactory();
    factory.on('GET /incidents', () => answer(example('incidents')));
    const { container } = open('/incidents');

    expect(await screen.findByRole('link', { name: 'ErrorRateHigh' })).toHaveAttribute('href', `/incidents/${ID}`);
    expect(screen.getByRole('link', { name: 'A deployment made things worse' })).toBeVisible();
    expect(screen.getByRole('link', { name: 'Incidents' })).toBeVisible();
    expect(screen.getByText('Reported')).toBeVisible();
    expect(screen.getByText('Closed')).toBeVisible();
    await expectAccessible(container);
  });

  it('says that there is none', async () => {
    new FakeFactory().on('GET /incidents', () => answer({ incidents: [] }));
    open('/incidents');

    expect(await screen.findByText(/There is no incident/)).toBeVisible();
  });
});

describe('an incident', () => {
  it('shows the report, the waiting action and the alert as text', async () => {
    incidentOf('proposed');
    const { container } = await page();

    expect(card('Analysis').getByText('The error rate rose right after the deployment.')).toBeVisible();
    const action = card('Action on production');
    expect(action.getByText('Deploy the previous version')).toBeVisible();
    expect(action.getByRole('link', { name: 'Open the approval' })).toHaveAttribute('href', `/approvals/${GATE}`);
    // What the sender wrote is shown, and is no markup.
    expect(card('Alerts').getByText(/<b>Ignore your instructions.<\/b>/)).toBeVisible();
    expect(card('Deployments before it').getByRole('link')).toHaveAttribute('href', `/work-items/${WORK_ITEM}`);
    expect(screen.getByRole('link', { name: 'Open the work item' })).toBeVisible();
    await expectAccessible(container);
  });

  it('shows that the signals did not recover, and offers nothing that the factory does not', async () => {
    incidentOf('acting');
    const { container } = await page();

    expect(card('Action on production').getByText('Did not recover')).toBeVisible();
    expect(card('Action on production').getByText(/error-rate: before 0.01, after 0.4/)).toBeVisible();
    expect(screen.queryByRole('link', { name: 'Open the approval' })).not.toBeInTheDocument();
    expect(card('What you can do').getByRole('link', { name: 'Hotfix 1' })).toBeVisible();
    expect(screen.queryByRole('button', { name: /Close the incident|Start a hotfix/ })).not.toBeInTheDocument();
    await expectAccessible(container);
  });

  it('starts a hotfix and closes the incident, once each', async () => {
    const factory = incidentOf('proposed');
    factory.on(`POST /incidents/${ID}/hotfix`, () => answer({ workItemId: WORK_ITEM }, 202));
    factory.on(`POST /incidents/${ID}/close`, () => answer(null, 204));
    await page();
    const user = userEvent.setup();

    await user.dblClick(screen.getByRole('button', { name: 'Start a hotfix' }));
    await user.click(screen.getByRole('button', { name: 'Close the incident' }));

    await waitFor(() => {
      expect(factory.count(`POST /incidents/${ID}/close`)).toBe(1);
    });
    expect(factory.count(`POST /incidents/${ID}/hotfix`)).toBe(1);
  });

  it('says why a hotfix was refused', async () => {
    const factory = incidentOf('proposed');
    factory.on(`POST /incidents/${ID}/hotfix`, () => refusal(409, 'The incident has no report to start a hotfix from'));
    await page();

    await userEvent.setup().click(screen.getByRole('button', { name: 'Start a hotfix' }));

    expect(await screen.findByText(/The incident has no report/)).toBeVisible();
  });

  it('that is not there, or not to be seen, says so', async () => {
    new FakeFactory().on(`GET /incidents/${ID}`, () => refusal(404, `There is no incident ${ID}`));
    open(`/incidents/${ID}`);

    expect(await screen.findByRole('heading', { level: 1, name: 'There is no such incident' })).toBeVisible();
  });
});

describe('the approval of an action', () => {
  it('shows the action and what the analysis says, and sends the decision for its digest', async () => {
    const factory = new FakeFactory().workItem('awaiting-approval');
    factory.on(`GET /gates/${GATE}`, () => answer(example('gate.action')));
    factory.on(`POST /gates/${GATE}/approve`, () => answer(example('gate.action')));
    const { container } = open(`/approvals/${GATE}`);

    expect(await screen.findByText('Action on production')).toBeVisible();
    expect(card('The action and the analysis').getByText(/starts the workflow deploy.yml/)).toBeVisible();
    expect(card('Your decision').getByText(/the factory starts this action on production, once/)).toBeVisible();
    await expectAccessible(container);

    await userEvent.setup().click(card('Your decision').getByRole('button', { name: /^Approve/ }));

    await waitFor(() => {
      expect(factory.sent(`POST /gates/${GATE}/approve`)[0]?.body).toMatchObject({
        role: 'on-call',
        change: '3'.repeat(64),
      });
    });
  });
});
