import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { queries } from '../api/queries';
import type { Campaign } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted, Words } from '../components/Untrusted';
import { PageHeader } from '../shell/Page';
import { steersCampaigns, useSession } from '../shell/session';
import { CampaignForm } from './CampaignForm';
import { CampaignRepositories } from './CampaignRepositories';
import { CampaignStatus } from './CampaignStatus';

export function CampaignPage() {
  const { id = '' } = useParams();
  const campaign = useQuery(queries.campaign(id));
  const steers = steersCampaigns(useSession());
  return (
    <Loaded query={campaign}>
      {(found) => (
        <>
          <PageHeader
            title={found.title}
            name={<Untrusted text={found.title} />}
            above={<Link to="/campaigns">Campaigns</Link>}
            below={<Status kind="campaign" value={found.status} />}
          />
          {found.status === 'PREPARING' ? (
            <>
              <Brief campaign={found} steers={steers} />
              <CampaignRepositories campaign={found} steers={steers} />
            </>
          ) : (
            <>
              <CampaignStatus campaign={found} steers={steers} />
              <Brief campaign={found} steers={false} />
            </>
          )}
        </>
      )}
    </Loaded>
  );
}

/** What the campaign asks for; while it is prepared, an operator changes it here. */
function Brief({ campaign, steers }: { campaign: Campaign; steers: boolean }) {
  const [changing, setChanging] = useState(false);
  return (
    <Card title="The brief">
      {changing ? (
        <div className={ui.stack}>
          <CampaignForm
            campaign={campaign}
            done={() => {
              setChanging(false);
            }}
          />
          <div className={ui.actions}>
            <button
              type="button"
              className={ui.button}
              onClick={() => {
                setChanging(false);
              }}
            >
              Not now
            </button>
          </div>
        </div>
      ) : (
        <div className={ui.stack}>
          <Words text={campaign.instructions} />
          <h3>Acceptance criteria</h3>
          {campaign.criteria.length === 0 ? (
            <p>None yet: the start needs at least one.</p>
          ) : (
            <ul className={ui.list}>
              {campaign.criteria.map((criterion) => (
                <li key={criterion.id}>
                  <strong className={ui.code}>{criterion.id}</strong> <Untrusted text={criterion.text} />
                </li>
              ))}
            </ul>
          )}
          <p className={ui.muted}>
            Searched for: <Untrusted text={searched(campaign)} />
          </p>
          {steers && (
            <div className={ui.actions}>
              <button
                type="button"
                className={ui.button}
                onClick={() => {
                  setChanging(true);
                }}
              >
                Change
              </button>
            </div>
          )}
        </div>
      )}
    </Card>
  );
}

function searched({ search }: Campaign): string {
  switch (search.kind) {
    case 'advisory':
      return `the vulnerability ${search.id ?? ''}`;
    case 'dependency':
      return `the ${search.ecosystem ?? ''} dependency ${search.name ?? ''}${
        search.version === null || search.version === '' ? '' : `, other than version ${search.version}`
      }`;
    default:
      return `the text ${search.text ?? ''}`;
  }
}
