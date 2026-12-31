import { useState } from 'react';
import { Link } from 'react-router';
import { useSend } from '../api/queries';
import type { Campaign, CampaignRepository } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { projectName } from '../components/project';
import { Chip, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { OutsideLink, Untrusted } from '../components/Untrusted';
import { Moment, Money, plural, usd } from '../components/values';
import { Decide } from './AgentActions';
import { counts, stopped } from './Campaigns';

/** Those that need a person first, then those that are worked on, then what is over. */
function need(repository: CampaignRepository): number {
  switch (repository.state) {
    case 'BLOCKED':
      return 0;
    case 'IN_REVIEW':
      return 1;
    case 'WAITING':
      return repository.waitingReason === null ? 4 : 2;
    case 'IN_PROGRESS':
      return 3;
    case 'CANCELLED':
      return 5;
    default:
      return 6;
  }
}

/** A campaign that has started: where it stands, what a person can do, and each repository. */
export function CampaignStatus({ campaign, steers }: { campaign: Campaign; steers: boolean }) {
  const chosen = campaign.repositories
    .filter(({ state }) => state !== null)
    .sort((one, other) => need(one) - need(other) || one.name.localeCompare(other.name));
  return (
    <>
      <Summary campaign={campaign} />
      {steers && <Actions campaign={campaign} />}
      <Card title="Repositories">
        <ul className={ui.list}>
          {chosen.map((repository) => (
            <li key={repository.name}>
              <Target campaign={campaign} repository={repository} steers={steers} />
            </li>
          ))}
        </ul>
      </Card>
    </>
  );
}

function Summary({ campaign }: { campaign: Campaign }) {
  return (
    <Card title="Where it stands" waiting={campaign.status === 'STOPPED'}>
      <div className={ui.stack}>
        <div className={ui.chips}>
          <Status kind="campaign" value={campaign.status} />
          {!campaign.pilotOver && campaign.status === 'RUNNING' && <Chip>Pilot first</Chip>}
        </div>
        <p>{counts(campaign)}.</p>
        <p>
          {campaign.failedCounted} of {plural(campaign.endedCounted, 'repository', 'repositories')} that ended or are
          blocked failed; it stops above {campaign.limits.maxFailedPercent}%.
        </p>
        <p>
          Cost <Money cost={{ usd: campaign.costUsd, complete: campaign.costComplete }} none="None recorded" />
          {campaign.budgetUsd !== null && <> of a budget of {usd(campaign.budgetUsd)}</>}.
        </p>
        {campaign.stopCause !== null && (
          <p>
            <strong>{stopped(campaign.stopCause)}.</strong>{' '}
            {campaign.stopReason !== null && <Untrusted text={campaign.stopReason} />} No further repository starts until
            an operator resumes it. Work that started goes on.
          </p>
        )}
        {campaign.startedBy !== null && campaign.startedAt !== null && (
          <p className={ui.muted}>
            The brief was approved by {campaign.startedBy}, <Moment at={campaign.startedAt} />.
          </p>
        )}
      </div>
    </Card>
  );
}

function Actions({ campaign }: { campaign: Campaign }) {
  const { id, revision, status } = campaign;
  if (status === 'DONE' || status === 'ENDED') {
    return null;
  }
  const path = (action: string) => `/campaigns/${id}/${action}`;
  return (
    <Card title="Steer">
      <div className={ui.stack}>
        <div className={ui.actions}>
          {status === 'RUNNING' && (
            <Decide
              decision={{
                name: 'Stop',
                title: 'Stop the campaign',
                effect: <p>No further repository starts. Work that started goes on, and open pull requests stay.</p>,
                path: path('stop'),
                reason: 'optional',
                body: ({ reason }) => ({ revision, reason: reason.trim() === '' ? null : reason }),
              }}
            />
          )}
          {status === 'STOPPED' && (
            <Decide
              decision={{
                name: 'Resume',
                title: 'Resume the campaign',
                effect: (
                  <p>
                    Waiting repositories start again as the limits allow. The {plural(campaign.failed, 'failure')} so far
                    no longer count, and it stops again only when new ones exceed the limit.
                  </p>
                ),
                path: path('resume'),
                reason: 'required',
                body: ({ reason }) => ({ revision, reason }),
              }}
            />
          )}
          <Decide
            decision={{
              name: 'End and keep the work',
              title: 'End the campaign and keep its work',
              effect: <p>Waiting repositories never start. Work that started goes on, and open pull requests stay.</p>,
              path: path('end'),
              body: () => ({ revision, cancelWork: false }),
            }}
          />
          <Decide
            decision={{
              name: 'End and cancel the work',
              title: 'End the campaign and cancel its work',
              effect: (
                <p>Waiting repositories never start. Open work is cancelled, and its open pull requests are closed.</p>
              ),
              danger: true,
              path: path('end'),
              body: () => ({ revision, cancelWork: true }),
            }}
          />
        </div>
        <Budget campaign={campaign} />
      </div>
    </Card>
  );
}

/** The one thing that can change after the start. */
function Budget({ campaign }: { campaign: Campaign }) {
  const [amount, setAmount] = useState<string | null>(null);
  const text = amount ?? (campaign.budgetUsd === null ? '' : String(campaign.budgetUsd));
  const saving = useSend<number | null, Campaign>(
    () => `/campaigns/${campaign.id}`,
    (budgetUsd) => ({
      revision: campaign.revision,
      title: campaign.title,
      instructions: campaign.instructions,
      criteria: campaign.criteria.map(({ text: criterion }) => criterion),
      search: campaign.search,
      limits: campaign.limits,
      urgentReason: campaign.urgentReason,
      budgetUsd,
    }),
    { method: 'PUT' },
  );
  return (
    <form
      className={ui.form}
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        saving.send(text.trim() === '' ? null : Number(text.trim().replace(',', '.')), () => {
          setAmount(null);
        });
      }}
    >
      <label className={ui.field}>
        Budget in USD
        <input
          inputMode="decimal"
          autoComplete="off"
          value={text}
          onChange={(event) => {
            setAmount(event.target.value);
          }}
        />
      </label>
      <Problem error={saving.problem} doing="The budget was not changed." />
      <div className={ui.actions}>
        <button type="submit" className={ui.button} disabled={saving.pending || amount === null}>
          Change the budget
        </button>
      </div>
    </form>
  );
}

function Target({
  campaign,
  repository,
  steers,
}: {
  campaign: Campaign;
  repository: CampaignRepository;
  steers: boolean;
}) {
  const { name, state, pullRequest, workItemId } = repository;
  return (
    <div className={ui.stack}>
      <div className={ui.chips}>
        <strong>{name}</strong>
        <span className={ui.muted}>{projectName(repository.project)}</span>
        {state !== null && <Status kind="target" value={state} />}
        {repository.pilot && <Chip>Pilot</Chip>}
        {repository.addedByHand && <Chip>Added by a person</Chip>}
        {repository.excused && <Chip>Failure accepted</Chip>}
      </div>
      {repository.blockedReason !== null && (
        <p>
          <Untrusted text={repository.blockedReason} />
        </p>
      )}
      {repository.waitingReason !== null && (
        <p>
          <Untrusted text={repository.waitingReason} />
        </p>
      )}
      <div className={ui.chips}>
        {pullRequest !== null && (
          <OutsideLink url={pullRequest.url}>Pull request {pullRequest.number} of {name}</OutsideLink>
        )}
        {workItemId !== null && <Link to={`/work-items/${workItemId}`}>Work item of {name}</Link>}
        {steers && state === 'WAITING' && campaign.status !== 'DONE' && campaign.status !== 'ENDED' && (
          <Decide
            decision={{
              name: `Leave out ${name}`,
              title: `Leave out ${name}`,
              effect: <p>Its work never starts. The other repositories are not affected.</p>,
              path: `/campaigns/${campaign.id}/leave-out`,
              body: () => ({ revision: campaign.revision, repository: name }),
            }}
          />
        )}
      </div>
    </div>
  );
}
