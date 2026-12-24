import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router';
import { queries } from '../api/queries';
import { Card, Loaded } from '../components/Card';
import { Chip, Tier } from '../components/Status';
import { firstLine } from '../components/text';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { projectName } from '../components/project';
import { Elapsed } from '../components/values';
import { PageHeader } from '../shell/Page';

export function Approvals() {
  const gates = useQuery(queries.openGates);
  const scopes = useQuery(queries.scopeApprovals);
  return (
    <>
      <PageHeader title="Approvals" above="Specifications, changes and the scopes of iterations that wait for your decision, the oldest first" />
      <Card title="Waiting for you">
        <Loaded query={gates}>
          {(open) =>
            open.length === 0 ? (
              <p>Nothing waits for your decision.</p>
            ) : (
              <ul className={ui.list}>
                {open.map((gate) => (
                  <li key={gate.id} className={ui.row}>
                    <span>
                      <Link to={`/approvals/${gate.id}`}>
                        <strong>
                          <Untrusted text={firstLine(gate.description)} />
                        </strong>
                      </Link>
                      <br />
                      <span className={ui.muted}>
                        {gate.repository} · {projectName(gate.project)} · after the stage {gate.stage} · needs {gate.missingRoles.join(' and ')}
                      </span>
                    </span>
                    <span className={ui.chips}>
                      {gate.subject === 'SPECIFICATION' ? <Chip>Specification</Chip> : <Tier tier={gate.tier} />}
                      <span className={ui.muted}>
                        waiting for <Elapsed since={gate.waitingSince} />
                      </span>
                    </span>
                  </li>
                ))}
              </ul>
            )
          }
        </Loaded>
      </Card>
      {(scopes.data === undefined || scopes.data.length > 0) && (
        <Card title="Scopes of iterations">
          <Loaded query={scopes}>
            {(open) => (
              <ul className={ui.list}>
                {open.map((scope) => (
                  <li key={`${scope.project}/${String(scope.iteration)}/${String(scope.change)}`} className={ui.row}>
                    <span>
                      <Link to={`/projects/${scope.project}/iterations/${String(scope.iteration)}`}>
                        <strong>
                          {scope.change === null
                            ? `Scope of iteration ${String(scope.iteration)}`
                            : `Change ${String(scope.change)} of iteration ${String(scope.iteration)}`}
                        </strong>
                      </Link>
                      <br />
                      <span className={ui.muted}>
                        {projectName(scope.project)} · <Untrusted text={firstLine(scope.goal)} /> · by {scope.submittedBy} ·
                        needs {scope.roles.join(' or ')}
                      </span>
                    </span>
                    <span className={ui.muted}>
                      waiting for <Elapsed since={scope.waitingSince} />
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </Loaded>
        </Card>
      )}
    </>
  );
}
