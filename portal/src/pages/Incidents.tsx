import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { queries } from '../api/queries';
import type { Incident } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { Moment, plural } from '../components/values';
import { PageHeader } from '../shell/Page';

/** What went wrong in production, in the repositories that the person may see, the newest first. */
export function Incidents() {
  const incidents = useQuery(queries.incidents);
  return (
    <>
      <PageHeader title="Incidents" />
      <Card title="All incidents">
        <Loaded query={incidents}>
          {({ incidents: found }) =>
            found.length === 0 ? (
              <p>There is no incident. An alert or a deployment that made things worse opens one.</p>
            ) : (
              <ul className={ui.list}>
                {found.map((incident) => (
                  <li key={incident.id} className={ui.row}>
                    <span>
                      <Link to={`/incidents/${incident.id}`}>
                        <strong>
                          <Untrusted text={incidentTitle(incident)} />
                        </strong>
                      </Link>
                      <br />
                      <span className={ui.muted}>
                        {incident.repository} · opened <Moment at={incident.openedAt} />
                        {incident.received > 0 && <> · {plural(incident.received, 'alert')}</>}
                      </span>
                    </span>
                    <span className={ui.chips}>
                      <Status kind="incident" value={incident.state} />
                      {incident.execution?.recovery != null && (
                        <Status kind="recovery" value={incident.execution.recovery} />
                      )}
                    </span>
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

/** The name of the alert, which its sender chose, or what else opened the incident. */
export function incidentTitle(incident: Incident): string {
  const name = incident.alerts[0]?.labels['alertname'];
  return name ?? (incident.alerts.length === 0 ? 'A deployment made things worse' : 'Alert without a name');
}
