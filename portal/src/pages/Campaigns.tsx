import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { queries } from '../api/queries';
import type { CampaignSummary } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Status, describe } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { Moment, plural } from '../components/values';
import { PageHeader } from '../shell/Page';
import { steersCampaigns, useSession } from '../shell/session';

/** Every campaign, the newest first. */
export function Campaigns() {
  const campaigns = useQuery(queries.campaigns);
  const steers = steersCampaigns(useSession());
  return (
    <>
      <PageHeader title="Campaigns">
        {steers && (
          <Link to="/campaigns/new" className={ui.primary}>
            New campaign
          </Link>
        )}
      </PageHeader>
      <Card title="All campaigns">
        <Loaded query={campaigns}>
          {(found) =>
            found.length === 0 ? (
              <p>There is no campaign yet. A campaign makes one change across many repositories.</p>
            ) : (
              <ul className={ui.list}>
                {found.map((campaign) => (
                  <li key={campaign.id}>
                    <CampaignRow campaign={campaign} />
                  </li>
                ))}
              </ul>
            )
          }
        </Loaded>
      </Card>
    </>
  );
}

export function CampaignRow({ campaign }: { campaign: CampaignSummary }) {
  return (
    <div className={ui.stack}>
      <div className={ui.row}>
        <Link to={`/campaigns/${campaign.id}`}>
          <strong>
            <Untrusted text={campaign.title} />
          </strong>
        </Link>
        <Status kind="campaign" value={campaign.status} />
      </div>
      <p className={ui.muted}>
        {counts(campaign)} · created <Moment at={campaign.createdAt} />
        {campaign.stopCause !== null && <> · {stopped(campaign.stopCause)}</>}
      </p>
    </div>
  );
}

export function counts(campaign: CampaignSummary): string {
  return `${plural(campaign.done, 'repository', 'repositories')} done, ${String(campaign.open)} open, ${String(
    campaign.failed,
  )} failed, ${String(campaign.waiting)} waiting`;
}

export function stopped(cause: string): string {
  return describe('stopCause', cause).words;
}
