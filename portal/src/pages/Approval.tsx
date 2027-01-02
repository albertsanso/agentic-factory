import { useQuery } from '@tanstack/react-query';
import { useMemo } from 'react';
import { Link, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries } from '../api/queries';
import type { Evidence, Gate, WorkItem } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Findings } from '../components/findings';
import { PreviewPanel } from '../components/Preview';
import { Problem } from '../components/Problem';
import { Chip, Missing, Status, Tier } from '../components/Status';
import { firstLine, reveal } from '../components/text';
import { projectName } from '../components/project';
import ui from '../components/ui.module.css';
import { Untrusted, Words } from '../components/Untrusted';
import { Elapsed, Moment } from '../components/values';
import { Changes, DownloadChange, readChange } from '../diff/Changes';
import { PageHeader } from '../shell/Page';
import { Decide } from './Decide';
import { Decisions, RiskReasons } from './Gates';
import { latestOfEachStage } from './Results';
import { SpecificationApproval } from './SpecificationApproval';

export function Approval() {
  const id = useParams().id ?? '';
  const gate = useQuery(queries.gate(id));
  if (gate.data !== undefined) {
    return <Details key={id} gate={gate.data} />;
  }
  const unknown = gate.error instanceof ApiProblem && [400, 404].includes(gate.error.status);
  return (
    <>
      <PageHeader title={unknown ? 'There is no such approval' : 'Approval'} />
      {unknown ? (
        <p>
          Go to the <Link to="/approvals">approvals</Link>.
        </p>
      ) : gate.error === null ? (
        <p role="status">Loading…</p>
      ) : (
        <Problem error={gate.error} />
      )}
    </>
  );
}

function Details({ gate }: { gate: Gate }) {
  const workItem = useQuery(queries.workItem(gate.workItemId));
  const title = workItem.data === undefined ? 'Approval' : firstLine(workItem.data.description);
  const open = gate.status === 'OPEN';
  const specification = gate.subject === 'SPECIFICATION';

  return (
    <>
      <PageHeader
        title={reveal(title)}
        name={<Untrusted text={title} />}
        above={
          <>
            <Link to="/approvals">Approvals</Link> / {projectName(gate.project)} / {workItem.data?.repository} / after the stage {gate.stage}
          </>
        }
        below={
          <div className={ui.chips}>
            <Status kind="gate" value={gate.status} />
            {specification ? <Chip>Specification</Chip> : gate.subject === 'ACTION' ? <Chip>Action on production</Chip> : <Tier tier={gate.tier} />}
            <span className={ui.muted}>
              {open ? (
                <>
                  waiting for <Elapsed since={gate.openedAt} />
                </>
              ) : (
                <>
                  opened <Moment at={gate.openedAt} />
                </>
              )}
            </span>
          </div>
        }
      >
        <Link to={`/work-items/${gate.workItemId}`} className={ui.button}>
          Open the work item
        </Link>
      </PageHeader>
      {gate.subject === 'ACTION' ? (
        <ActionApproval gate={gate} />
      ) : specification ? (
        <SpecificationApproval gate={gate} workItem={workItem.data} />
      ) : (
        <ChangeApproval gate={gate} workItem={workItem.data} />
      )}
    </>
  );
}

/** What would be started on production, with every input, and what the analysis says. */
function ActionApproval({ gate }: { gate: Gate }) {
  return (
    <>
      <Card title="The action and the analysis">
        <EvidenceList evidence={gate.evidence} />
      </Card>
      <Card title="Decisions">
        <Decisions gate={gate} />
      </Card>
      <Decide gate={gate} shown={gate.change} />
    </>
  );
}

function ChangeApproval({ gate, workItem }: { gate: Gate; workItem: WorkItem | undefined }) {
  const reports = useQuery(queries.reports(gate.workItemId));
  const verifications = useQuery(queries.verifications(gate.workItemId));
  // Only of this gate and of the digest it names, so polling does not load it again.
  const change = useQuery(queries.change(gate.workItemId, `${gate.id} ${gate.change}`));
  const read = useMemo(() => (change.data === undefined ? null : readChange(change.data)), [change.data]);
  const isOther = change.data !== undefined && change.data.digest !== gate.change;
  const files = isOther ? null : (read?.files ?? null);

  return (
    <>
      {workItem !== undefined && (
        <Card title="What was asked for">
          <Words text={workItem.description} />
          <p className={ui.muted}>By {workItem.requester}</p>
        </Card>
      )}
      <Card title="Change">
        <div className={ui.stack}>
          {isOther && (
            <p role="alert" className={ui.problem}>
              The change that was loaded is not the one that this approval is about, so it is not shown and there is
              nothing to decide here.
            </p>
          )}
          {!isOther && read?.problem != null && (
            <p role="alert" className={ui.problem}>
              The change cannot be shown, so it cannot be decided here. {read.problem} Download it to read it.
            </p>
          )}
          {change.data === undefined && change.error !== null && (
            <Problem error={change.error} doing="The change cannot be loaded, so there is nothing to decide yet." />
          )}
          {change.data === undefined && change.error === null && <p role="status">Loading the change…</p>}
          <div className={ui.actions}>
            {(isOther || (change.data === undefined && change.error !== null)) && (
              <button type="button" className={ui.button} onClick={() => void change.refetch()}>
                Load it again
              </button>
            )}
            <DownloadChange workItemId={gate.workItemId} />
            {files !== null && change.data?.baseCommit != null && (
              <span className={ui.muted}>
                compared with the commit <span className={ui.code}>{change.data.baseCommit}</span>
              </span>
            )}
          </div>
          {files !== null && <Changes files={files} />}
        </div>
      </Card>
      <PreviewPanel workItemId={gate.workItemId} />
      <Card title="Open findings">
        <Loaded query={verifications}>
          {(checked) => (
            <Loaded query={reports}>
              {(reported) => {
                const findings = [
                  ...latestOfEachStage(checked).flatMap((verification) =>
                    verification.findings
                      .filter((finding) => finding.acceptedBy === null)
                      .map((finding) => ({ ...finding, about: `${finding.check}, found by the checks of the factory` })),
                  ),
                  ...reported.flatMap((report) =>
                    report.findings.map((finding) => ({
                      ...finding,
                      about: `${finding.category}, found by the agent “${report.role}”`,
                    })),
                  ),
                ];
                return findings.length === 0 ? (
                  <Missing why={checked.length === 0 ? 'None. The factory checked nothing itself.' : 'None.'} />
                ) : (
                  <Findings findings={findings} />
                );
              }}
            </Loaded>
          )}
        </Loaded>
      </Card>
      <Card title="Evidence when the approval was asked for">
        <EvidenceList evidence={gate.evidence} />
      </Card>
      <Card title={`Why tier ${String(gate.tier)}`}>
        <RiskReasons reasons={gate.reasons} />
      </Card>
      <Card title="Who wrote the change">
        {gate.authors.length === 0 ? (
          <p>Only agents.</p>
        ) : (
          <p>
            Agents, and people who pushed commits: <Untrusted text={gate.authors.join(', ')} />. They cannot decide about
            it.
          </p>
        )}
      </Card>
      <Card title="Decisions">
        <Decisions gate={gate} />
      </Card>
      <Decide gate={gate} shown={files === null ? null : (change.data?.digest ?? null)} />
    </>
  );
}

const CHECKS: Record<string, string> = {
  TIER: 'Risk tier',
  AGENT_RAISED_TIER: 'An agent raised the tier',
  DELETED_FILE: 'Deleted file',
  BINARY_FILE: 'Binary file, which cannot be read here',
  REPORT: 'Report',
  FINDING: 'Finding',
  CRITERION: 'Acceptance criterion',
  SPECIFICATION: 'Specification',
  ASSUMPTION: 'Assumption',
  ACTION: 'Action',
};

function EvidenceList({ evidence }: { evidence: Evidence[] }) {
  return evidence.length === 0 ? (
    <Missing why="Nothing was recorded." />
  ) : (
    <ul className={ui.list}>
      {evidence.map((item, index) => (
        <li key={index} className={ui.stack}>
          <div className={ui.chips}>
            <Status kind="evidence" value={item.mark} />
            <span>{CHECKS[item.check] ?? item.check}</span>
            {item.subject !== null && (
              <span className={ui.code}>
                <Untrusted text={item.subject} />
              </span>
            )}
          </div>
          {item.detail !== null && <Words text={item.detail} agent={item.agentRole} />}
        </li>
      ))}
    </ul>
  );
}
